/*
 * Copyright 2011-2026 The OTP authors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package de.dkfz.tbi.otp.cron

import grails.web.mapping.LinkGenerator
import groovy.transform.CompileDynamic
import groovy.util.logging.Slf4j
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component

import de.dkfz.tbi.otp.ProjectSelectionService
import de.dkfz.tbi.otp.dataprocessing.ProcessingOption
import de.dkfz.tbi.otp.ngsdata.UserProjectRole
import de.dkfz.tbi.otp.ngsdata.UserProjectRoleService
import de.dkfz.tbi.otp.ngsdata.UserProjectRoleService.OperatorAction
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.security.User
import de.dkfz.tbi.otp.security.user.identityProvider.IdentityProvider
import de.dkfz.tbi.otp.security.user.identityProvider.data.IdpUserDetails
import de.dkfz.tbi.otp.utils.MessageSourceService
import de.dkfz.tbi.otp.utils.SystemUserService

@CompileDynamic
@Component
@Slf4j
class CheckFileAccessInconsistenciesForUsersWithProjectRoleJob extends AbstractScheduledJob {

    static final String SUBJECT = "User Management Inconsistencies status"

    /**
     * the header of the table of inconsistencies
     */
    static final String HEADER = [
            "in Unix-group",
            "File Access (OTP)",
            "ldap deact.",
            "planned deact.",
            "enabled in OTP",
            "user",
            "project",
            "unix group",
            "Command to add/remove user from group",
    ].join('\t')

    @Autowired
    IdentityProvider identityProvider

    @Autowired
    UserProjectRoleService userProjectRoleService

    @Autowired
    SystemUserService systemUserService

    @Autowired
    MessageSourceService messageSourceService

    @Autowired
    LinkGenerator linkGenerator

    @Override
    void wrappedExecute() {
        String mailContent = generateReportForUsersInOtpWithProjectRoleWithHeader()
        if (mailContent) {
            mailHelperService.saveMail(SUBJECT, mailContent)
        }
    }

    String generateReportForUsersInOtpWithProjectRoleWithHeader() {
        String body = generateReportForUsersInOtpWithProjectRole()
        return body ? HEADER + '\n' + body : ''
    }

    String generateReportForUsersInOtpWithProjectRole() {
        List<String> content = []

        List<User> userList = User.findAllByUsernameIsNotNull()
        Map<String, IdpUserDetails> ldapUserDetailsByUsername = identityProvider.getIdpUserDetailsByUserList(userList).collectEntries {
            [(it.username): it]
        }

        UserProjectRole.createCriteria().list {
            'in'('user', userList)
            project {
                ne('state', Project.State.DELETED)
            }
        }.each { UserProjectRole userProjectRole ->
            User user = userProjectRole.user
            Project project = userProjectRole.project

            boolean fileAccessInOtp = userProjectRole.accessToFiles
            List<String> groupsOfUser = ldapUserDetailsByUsername[user.username]?.memberOfGroupList ?: []
            boolean fileAccessInLdap = project.unixGroup in groupsOfUser
            boolean ldapDeactivated = identityProvider.isUserDeactivated(user)

            // if the user has no file access in LDAP, but has it in OTP, and there has been no request to change it, set it to false and send a notification
            if (fileAccessInOtp && !fileAccessInLdap && !userProjectRole.fileAccessChangeRequested) {
                systemUserService.useSystemUserAsOperator {
                    userProjectRoleService.setAccessToFiles(userProjectRole, false, true)
                    notifyUserAboutFileAccessChangeThroughCron(userProjectRole)
                }
            } else if (fileAccessInOtp != fileAccessInLdap) {
                content << [
                        fileAccessInLdap,
                        fileAccessInOtp,
                        ldapDeactivated,
                        user.plannedDeactivationDate as boolean,
                        user.enabled,
                        user.username,
                        project.name,
                        project.unixGroup,
                        userProjectRoleService.getCommand(project.unixGroup, user.username, fileAccessInOtp ? OperatorAction.ADD : OperatorAction.REMOVE),
                ].join('\t')
            }
        }
        return content.sort().join('\n')
    }

    protected void notifyUserAboutFileAccessChangeThroughCron(UserProjectRole userProjectRole) {
        Project project = userProjectRole.project
        User user = userProjectRole.user

        String organisationName = processingOptionService.findOptionAsString(ProcessingOption.OptionName.ORGANISATION_NAME)
        String activeDirectory = organisationName ? "${organisationName} active directory" : "active directory"

        String itCoreFacilityName = processingOptionService.findOptionAsString(ProcessingOption.OptionName.IT_CORE_FACILITY)
        String itCoreFacility = itCoreFacilityName ? " by the ${itCoreFacilityName}" : ""

        String subject = messageSourceService.createMessage("projectUser.notification.fileAccessChange.subject.removed", [projectName: project.name])

        String projectUserLink = linkGenerator.link(
                controller: 'projectUser',
                action: 'index',
                absolute: true,
                params: [(ProjectSelectionService.PROJECT_SELECTION_PARAMETER): project.name],
        )

        String body = messageSourceService.createMessage("projectUser.notification.fileAccessChange.body.removed.cron", [
                realName             : user.realName,
                projectName          : project.name,
                projectUserLink      : projectUserLink,
                supportTeamSalutation: processingOptionService.findOptionAsString(ProcessingOption.OptionName.HELP_DESK_TEAM_NAME),
                activeDirectory      : activeDirectory,
                itCoreFacility       : itCoreFacility,
        ])
        mailHelperService.saveMail(subject, body, [user.email])
    }
}
