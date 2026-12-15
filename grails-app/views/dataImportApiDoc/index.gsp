%{--
  - Copyright 2011-2026 The OTP authors
  -
  - Permission is hereby granted, free of charge, to any person obtaining a copy
  - of this software and associated documentation files (the "Software"), to deal
  - in the Software without restriction, including without limitation the rights
  - to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
  - copies of the Software, and to permit persons to whom the Software is
  - furnished to do so, subject to the following conditions:
  -
  - The above copyright notice and this permission notice shall be included in all
  - copies or substantial portions of the Software.
  -
  - THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
  - IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
  - FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
  - AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
  - LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
  - OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
  - SOFTWARE.
  --}%
<%@ page contentType="text/html;charset=UTF-8" %>
<!DOCTYPE html>
<html>
<head>
    <meta name="layout" content="none"/>
    <title>Data Import API Documentation</title>
    <link rel="stylesheet" type="text/css" href="${otp.serverUrl()}/webjars/swagger-ui/5.18.2/swagger-ui.css"/>
</head>
<body>
<div id="swagger-ui"></div>
<script type="text/javascript" src="${otp.serverUrl()}/webjars/swagger-ui/5.18.2/swagger-ui-bundle.js"></script>
<script type="text/javascript">
    window.addEventListener('load', function () {
        SwaggerUIBundle({
            url: '${g.createLink(controller: 'dataImportApiDoc', action: 'spec')}',
            dom_id: '#swagger-ui',
            presets: [
                SwaggerUIBundle.presets.apis
            ],
            layout: 'BaseLayout'
        });
    });
</script>
</body>
</html>
