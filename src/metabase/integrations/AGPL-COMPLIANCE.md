GNU AFFERO GENERAL PUBLIC LICENSE
Version 3, 19 November 2007

Copyright (c) 2024 Metabase contributors

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.

===========================================================================

METABASE SSO & MCP INTEGRATION - AGPL COMPLIANCE STATEMENT

This directory contains the Metabase SSO (Single Sign-On) and MCP (Model Context Protocol)
integration implementation. All code in this directory and subdirectories is licensed
under the GNU Affero General Public License version 3 (AGPL-3.0).

IMPORTANT LEGAL NOTICES:

1. NETWORK INTERACTION PROVISION
   The AGPL has specific provisions for software that interacts with users over a network.
   This includes:
   - SSO authentication endpoints (/auth/sso/*)
   - MCP server endpoints (/api/mcp/*)
   - Admin API endpoints (/api/admin/sso-settings)
   
   If you modify this software and run it on a server accessible to users over a network,
   you MUST make the modified source code available to those users.

2. SOURCE CODE AVAILABILITY
   Under AGPL Section 13:
   "If you modify the Program, your modified version must prominently offer all users
   interacting with it remotely through a computer network ... an opportunity to receive
   the Corresponding Source of your version."
   
   This means if you deploy a modified version of this SSO/MCP integration on a server,
   you must provide access to the source code to all users who interact with it.

3. DERIVATIVE WORKS
   Any modifications, additions, or derivative works based on this code must be
   licensed under the same AGPL license.

4. COMMERCIAL USE
   You may use this software commercially, but you must comply with all AGPL requirements,
   including the network interaction provisions.

5. ATTRIBUTION
   You must retain all copyright notices and license information in the source code.

===========================================================================

FILE SPECIFIC NOTES:

- All *.clj files contain AGPL copyright headers
- The main LICENSE-AGPL.txt file in the root directory contains the full license text
- This README.md file provides additional compliance guidance
- The integration is designed to be AGPL-compliant by default

===========================================================================

FOR DEVELOPERS AND INTEGRATORS:

If you are integrating this code into your application:

1. Ensure your overall application complies with AGPL requirements
2. Document any modifications made to this code
3. Provide access to the complete source code if deploying a network-accessible service
4. Include all copyright and license notices

===========================================================================

CONTACT:

For questions about licensing or compliance:
- See the main Metabase project documentation
- Consult with legal counsel for specific compliance questions
- Refer to the Free Software Foundation's AGPL guidance

===========================================================================

ADDITIONAL RESOURCES:

- Full AGPL text: https://www.gnu.org/licenses/agpl-3.0.html
- AGPL FAQ: https://www.gnu.org/licenses/gpl-faq.html
- Metabase licensing: https://www.metabase.com/licensing/
