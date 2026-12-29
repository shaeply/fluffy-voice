@if "%DEBUG%"=="" @echo off
@rem Set local scope for the variables with windows NT shell
if "%VEC%"=="" set VEC=%CD%
@rem Change current directory and switch to the dir of this script
@rem If the script was invoked from a different directory, move to its dir
set DIRNAME=%~dp0
if "%DIRNAME%"=="" set DIRNAME=%VEC%
@rem This is normally unused
set VEC=%DIRNAME%
@rem Find java.exe
if defined JAVA_HOME goto :JAVA_HOME
set JAVA_EXE=java.exe
%JAVA_EXE% -version >NUL 2>&1
if %ERRORLEVEL% neq 0 goto :FAILURE
goto :FOUND

:JAVA_HOME
set JAVA_EXE=%JAVA_HOME%\bin\java.exe
if exist "%JAVA_EXE%" goto :FOUND

:FAILURE
echo.
echo Error: JAVA_HOME is not set and no 'java' command could be found in your PATH.
echo.
echo Please set the JAVA_HOME variable in your environment to match the
echo location of your Java installation.

:FOUND
@rem Setup the command line

set DEFAULT_JVM_OPTS="-Xmx64m" "-Xms64m"

set CLASSPATH=%DIRNAME%\gradle\wrapper\gradle-wrapper.jar


@rem Execute Gradle
"%JAVA_EXE%" %DEFAULT_JVM_OPTS% %JAVA_OPTS% %GRADLE_OPTS% -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %*
