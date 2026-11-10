-- Creates the SQL login the LMS web app connects with.
-- Run ONCE, as an administrator (sysadmin), after TCP/IP and mixed-mode authentication
-- are enabled (see the steps at the bottom of this file):
--
--   sqlcmd -S localhost\MSSQLSERVER2025 -E -C -i db\setup-sql-login.sql
--
-- 1) Replace CHANGE_ME_STRONG_PASSWORD below with a password of your own.
-- 2) Do not commit the edited file; keep the real password only in the app's settings.

USE master;
GO

IF SUSER_ID(N'lms_app') IS NULL
    CREATE LOGIN [lms_app] WITH PASSWORD = N'CHANGE_ME_STRONG_PASSWORD', CHECK_POLICY = ON;
GO

-- Lets the app create the lms_redukasyon database itself when it is missing.
ALTER SERVER ROLE [dbcreator] ADD MEMBER [lms_app];
GO

-- If the database already exists, give the login full rights inside it
-- (the app creates tables there on first start).
IF DB_ID(N'lms_redukasyon') IS NOT NULL
    EXEC (N'USE [lms_redukasyon];
            IF USER_ID(N''lms_app'') IS NULL CREATE USER [lms_app] FOR LOGIN [lms_app];
            ALTER ROLE [db_owner] ADD MEMBER [lms_app];');
GO

/* ---------------------------------------------------------------------------
   One-time server settings (done by you, in the Windows UI):

   A) Enable TCP/IP
      SQL Server Configuration Manager > SQL Server Network Configuration >
      Protocols for MSSQLSERVER2025 > TCP/IP > Enable.

   B) Allow SQL logins
      SSMS > right-click the server > Properties > Security >
      "SQL Server and Windows Authentication mode".

   C) Restart the "SQL Server (MSSQLSERVER2025)" service (once, after A and B).

   Then give the app its login. For Tomcat, create bin\setenv.bat in the Tomcat folder:

      set "CATALINA_OPTS=%CATALINA_OPTS% -DLMS_DB_USER=lms_app -DLMS_DB_PASSWORD=your-password"

   (or set LMS_DB_USER and LMS_DB_PASSWORD as environment variables). The app then
   drops integratedSecurity from the URL on its own.
--------------------------------------------------------------------------- */
