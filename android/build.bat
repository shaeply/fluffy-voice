@echo off
setlocal EnableDelayedExpansion
title Fluffy build

rem ===== Parse arguments =====
rem Usage: build.bat [release|debug] [clean]
rem   - first arg (or second when "clean" is first) selects the build type
rem   - "clean" wipes the dedicated Gradle cache home first, then builds
set "ARG1=%~1"
set "ARG2=%~2"
set "CLEAN=0"
if /i "%ARG1%"=="clean" (
  set "CLEAN=1"
  set "BUILD_TYPE=%ARG2%"
) else (
  set "BUILD_TYPE=%ARG1%"
)
if /i "%BUILD_TYPE%"=="release" (
  set "TASK=assembleRelease"
) else (
  set "TASK=assembleDebug"
)

set "ROOT=%~dp0"

echo ======================================================
echo   Fluffy (android\build.bat %BUILD_TYPE%)
echo   Task:    %TASK%
echo   Root:    %ROOT%
echo ======================================================
echo.

rem ===== 0a. Common toolchain env (env.bat) =====
rem builder.bat loads the common toolchain env before calling this script.
rem Standalone runs load it here: C:\Builder\toolchain\env.bat, or a
rem project-local toolchain\env.bat in the repo root. It provides JAVA_HOME,
rem ANDROID_HOME, CARGO_HOME, RUSTUP_HOME and the shared GRADLE_USER_HOME.
set "TOOLCHAIN_ENV="
if defined BUILDER_TOOLCHAIN if exist "%BUILDER_TOOLCHAIN%\env.bat" set "TOOLCHAIN_ENV=%BUILDER_TOOLCHAIN%\env.bat"
if not defined TOOLCHAIN_ENV if exist "C:\Builder\toolchain\env.bat" set "TOOLCHAIN_ENV=C:\Builder\toolchain\env.bat"
if not defined TOOLCHAIN_ENV if exist "%ROOT%..\toolchain\env.bat" set "TOOLCHAIN_ENV=%ROOT%..\toolchain\env.bat"
if defined TOOLCHAIN_ENV (
  echo [..] Loading common toolchain env: !TOOLCHAIN_ENV!
  call "!TOOLCHAIN_ENV!"
)
echo.

rem ===== 0. Gradle cache home =====
rem Toolchain env.bat (above, or by builder.bat) provides the shared
rem GRADLE_USER_HOME - keep it. Without a toolchain env, fall back to a
rem dedicated clean cache so a corrupted %USERPROFILE%\.gradle is never reused.
set "GRADLE_HOME=%USERPROFILE%\.gradle-clean"
if defined GRADLE_USER_HOME (
  echo [OK] GRADLE_USER_HOME=%GRADLE_USER_HOME%  (toolchain env)
  if not exist "%GRADLE_USER_HOME%" mkdir "%GRADLE_USER_HOME%"
) else (
  if "%CLEAN%"=="1" (
    if exist "%GRADLE_HOME%" (
      echo [..] Cleaning Gradle cache home: %GRADLE_HOME%
      rmdir /s /q "%GRADLE_HOME%"
    )
  )
  if not exist "%GRADLE_HOME%" (
    echo [..] Creating Gradle cache home: %GRADLE_HOME%
    mkdir "%GRADLE_HOME%"
  )
  rem Reuse the already-downloaded Gradle distribution from the default cache
  rem (if present) so we do not have to re-download it. Safe: the distribution
  rem itself is rarely corrupt; only the dependency caches tend to break.
  if exist "%USERPROFILE%\.gradle\wrapper\dists" (
    xcopy /e /i /q /y "%USERPROFILE%\.gradle\wrapper\dists" "%GRADLE_HOME%\wrapper\dists" >nul 2>&1
  )
  set "GRADLE_USER_HOME=%GRADLE_HOME%"
  echo [OK] GRADLE_USER_HOME=!GRADLE_USER_HOME!
)
echo.

rem ===== 1. JDK =====
set "JDK_BIN="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JDK_BIN=%JAVA_HOME%\bin\java.exe"
if not defined JDK_BIN for /f "delims=" %%J in ('where java 2^>nul') do if not defined JDK_BIN set "JDK_BIN=%%J"
if not defined JDK_BIN if exist "C:\Builder\toolchain\jdk\bin\java.exe" (
  set "JAVA_HOME=C:\Builder\toolchain\jdk"
  set "JDK_BIN=C:\Builder\toolchain\jdk\bin\java.exe"
)
if not defined JDK_BIN (
  echo [!] Java not found. Install JDK 17+ and set JAVA_HOME.
  exit /b 2
)
echo [OK] JDK: %JDK_BIN%
echo.

rem ===== 2. Android SDK =====
rem Marker: a usable SDK has a platforms\ directory. platform-tools alone is
rem not required to compile (adb is only needed for install tasks).
set "SDK="
if defined ANDROID_HOME if exist "%ANDROID_HOME%\platforms" set "SDK=%ANDROID_HOME%"
if not defined SDK if defined ANDROID_SDK_ROOT if exist "%ANDROID_SDK_ROOT%\platforms" set "SDK=%ANDROID_SDK_ROOT%"
if not defined SDK if exist "C:\Builder\toolchain\android-sdk\platforms" set "SDK=C:\Builder\toolchain\android-sdk"
if not defined SDK if exist "%ROOT%..\toolchain\android-sdk\platforms" set "SDK=%ROOT%..\toolchain\android-sdk"
if not defined SDK if exist "%LOCALAPPDATA%\Android\Sdk\platforms" set "SDK=%LOCALAPPDATA%\Android\Sdk"
if not defined SDK (
  echo [!] Android SDK not found. Set ANDROID_HOME or place toolchain\android-sdk.
  exit /b 2
)
echo [OK] SDK: %SDK%

rem Write local.properties.
rem NOTE: local.properties is parsed by java.util.Properties, where a backslash is an
rem escape char ('\t' becomes a TAB, '\a' a BELL), so a raw 'D:\...\toolchain\...'
rem path gets corrupted and Windows rejects it with "syntax error in file name".
rem Forward slashes are accepted by AGP on Windows and have no escape meaning.
set "SDK_FS=%SDK:\=/%"
echo sdk.dir=%SDK_FS%> "%ROOT%local.properties"
echo [OK] local.properties: sdk.dir=%SDK_FS%
rem The native shared-core build (build-shared-core.py) reads ANDROID_HOME directly,
rem not local.properties, so export the found SDK path for the whole build.
set "ANDROID_HOME=%SDK%"
set "ANDROID_SDK_ROOT=%SDK%"
echo [OK] ANDROID_HOME=%ANDROID_HOME%
echo.

rem ===== 2b. Python interpreter (for build-shared-core.py) =====
rem Gradle's shared-business.gradle reads GOV_PYTHON from the environment; on
rem Windows 'python3' is often absent, so resolve the best interpreter here and
rem export it. Never leave it unset so the native shared-core build works.
if not defined GOV_PYTHON (
  set "PYBIN="
  where py >nul 2>&1 && ( for /f "delims=" %%P in ('py -3 --version 2^>nul') do set "PYBIN=py -3" )
  if not defined PYBIN (
    where python >nul 2>&1 && ( for /f "delims=" %%P in ('python --version 2^>nul') do set "PYBIN=python" )
  )
  if not defined PYBIN (
    where python3 >nul 2>&1 && ( for /f "delims=" %%P in ('python3 --version 2^>nul') do set "PYBIN=python3" )
  )
  if not defined PYBIN (
    echo [!] Python not found. Install Python 3 and ensure it is on PATH.
    exit /b 2
  )
  set "GOV_PYTHON=!PYBIN!"
)
echo [OK] GOV_PYTHON=%GOV_PYTHON%
echo.

rem ===== 2c. Rust (cargo) for the shared core =====
rem build-shared-core.py needs cargo: on PATH, or %CARGO_HOME%\bin\cargo.exe.
rem Toolchain layout: <toolchain>\cargo\bin + <toolchain>\rustup. Find cargo,
rem derive CARGO_HOME/RUSTUP_HOME from it when unset, and put cargo on PATH
rem for this build session.
set "CARGO_BIN="
for /f "delims=" %%C in ('where cargo 2^>nul') do if not defined CARGO_BIN set "CARGO_BIN=%%C"
if not defined CARGO_BIN if defined CARGO_HOME if exist "%CARGO_HOME%\bin\cargo.exe" set "CARGO_BIN=%CARGO_HOME%\bin\cargo.exe"
if not defined CARGO_BIN if exist "%USERPROFILE%\.cargo\bin\cargo.exe" set "CARGO_BIN=%USERPROFILE%\.cargo\bin\cargo.exe"
if not defined CARGO_BIN if exist "C:\Builder\toolchain\cargo\bin\cargo.exe" set "CARGO_BIN=C:\Builder\toolchain\cargo\bin\cargo.exe"
if not defined CARGO_BIN if exist "%ROOT%..\toolchain\cargo\bin\cargo.exe" set "CARGO_BIN=%ROOT%..\toolchain\cargo\bin\cargo.exe"
if not defined CARGO_BIN (
  echo [!] Rust/cargo not found. Install Rust ^(rustup^) or place it in the common toolchain ^(toolchain\cargo^).
  exit /b 2
)
for %%D in ("%CARGO_BIN%") do set "CARGO_BIN_DIR=%%~dpD"
if not defined CARGO_HOME (
  rem CARGO_BIN_DIR is <cargo_home>\bin\ - its parent is CARGO_HOME
  for %%D in ("%CARGO_BIN_DIR%..") do set "CARGO_HOME=%%~fD"
)
if not defined RUSTUP_HOME (
  if exist "%CARGO_HOME%\..\rustup" (
    for %%D in ("%CARGO_HOME%\..\rustup") do set "RUSTUP_HOME=%%~fD"
  )
)
set "PATH=%CARGO_BIN_DIR%;%PATH%"
echo [OK] cargo: %CARGO_BIN%
set "CARGO_VER="
for /f "delims=" %%V in ('cargo --version 2^>nul') do if not defined CARGO_VER set "CARGO_VER=%%V"
if defined CARGO_VER echo     !CARGO_VER!
echo [OK] CARGO_HOME=%CARGO_HOME%
if defined RUSTUP_HOME echo [OK] RUSTUP_HOME=%RUSTUP_HOME%
if exist "%CARGO_BIN_DIR%rustup.exe" (
  "%CARGO_BIN_DIR%rustup.exe" target list --installed 2>nul | findstr /c:"aarch64-linux-android" >nul
  if errorlevel 1 (
    echo [!] Rust target aarch64-linux-android is not installed. Run:
    echo         "%CARGO_BIN_DIR%rustup.exe" target add aarch64-linux-android
    exit /b 2
  )
  echo [OK] Rust target aarch64-linux-android present.
)
echo.

rem ===== 2d. Download ONNX Runtime / sherpa-onnx AARs if missing =====
rem GigaAmRecognizer.kt and Silero VAD need ai.onnxruntime classes from these
rem AARs (app/libs/sherpa-onnx.aar + app/libs/onnxruntime-android.aar). They are
rem are committed in the repo; if missing, fetch them once with curl.
rem An AAR is itself a zip archive, so the onnxruntime download is saved directly
rem as .aar - no extraction needed.
set "LIBS=%ROOT%app\libs"
if not exist "%LIBS%" mkdir "%LIBS%"
set "SHERPA_AAR=%LIBS%\sherpa-onnx.aar"
set "ONNX_AAR=%LIBS%\onnxruntime-android.aar"
set "SHERPA_SHA=4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50"
set "ONNX_SHA=01518867f78241138b6aa25925802e843a4fa9085af8d303d49e35bbb52aff4d"
set "SHERPA_URL=https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar"
set "ONNX_URL=https://github.com/csukuangfj/onnxruntime-libs/releases/download/v1.28.2/onnxruntime-android-1.28.2.zip"
set "AAR_OK=1"
if not exist "%SHERPA_AAR%" (
    echo [..] Downloading sherpa-onnx.aar ...
    curl --fail --location --silent --show-error --output "%SHERPA_AAR%.tmp" "%SHERPA_URL%"
    if errorlevel 1 ( echo [!] sherpa-onnx.aar download failed; set AAR_OK=0 )
)
if not exist "%ONNX_AAR%" (
    echo [..] Downloading onnxruntime-android.aar ...
    curl --fail --location --silent --show-error --output "%ONNX_AAR%.tmp" "%ONNX_URL%"
    if errorlevel 1 ( echo [!] onnxruntime-android.aar download failed; set AAR_OK=0 )
)
rem Move temp downloads into place (AAR is already a zip, no extraction needed)
if exist "%SHERPA_AAR%.tmp" if not exist "%SHERPA_AAR%" move /y "%SHERPA_AAR%.tmp" "%SHERPA_AAR%" >nul
if exist "%ONNX_AAR%.tmp" if not exist "%ONNX_AAR%" move /y "%ONNX_AAR%.tmp" "%ONNX_AAR%" >nul
if not exist "%SHERPA_AAR%" ( echo [!] sherpa-onnx.aar missing; set AAR_OK=0 )
if not exist "%ONNX_AAR%" ( echo [!] onnxruntime-android.aar missing; set AAR_OK=0 )
if "!AAR_OK!"=="1" (
    echo [OK] sherpa-onnx.aar present.
    echo [OK] onnxruntime-android.aar present.
) else (
    echo [!] ONNX AARs are missing - the build will fail on ai.onnxruntime imports.
    echo     Check network access and re-run build.bat.
)
echo.

rem ===== 2e. Auto-install Android NDK if missing =====
rem build-shared-core.py needs an NDK. Do NOT make the user run sdkmanager manually:
rem if no NDK is present, pre-accept the licenses and install one automatically.
set "NDK_VER=28.2.13676358"
set "HAS_NDK=0"
for /d %%N in ("%SDK%\ndk\*") do set "HAS_NDK=1"
if "!HAS_NDK!"=="0" (
    echo [..] No Android NDK found in SDK - installing ndk;!NDK_VER! automatically ...
    if not exist "%SDK%\licenses" mkdir "%SDK%\licenses"
    if not exist "%SDK%\licenses\android-sdk-license" (
        echo 8933bad161af4178b1185d1a37fbf41ea5269c55> "%SDK%\licenses\android-sdk-license"
        echo d56f5187479451eabf01fb78af6dfcb131a6481e>> "%SDK%\licenses\android-sdk-license"
        echo 24333f8a63b6825ea9c5514f83c2829b004d1fee>> "%SDK%\licenses\android-sdk-license"
        echo 84831b9409646a918e30573bab4c9c91346d8abd> "%SDK%\licenses\android-sdk-preview-license"
    )
    set "SDKMAN="
    for /d %%C in ("%SDK%\cmdline-tools\*") do (
        if exist "%%C\bin\sdkmanager.bat" if not defined SDKMAN set "SDKMAN=%%C\bin\sdkmanager.bat"
    )
    if not defined SDKMAN (
        echo [!] sdkmanager not found under %SDK%\cmdline-tools - cannot auto-install NDK.
        echo     Install Android cmdline-tools into the SDK, or run manually:
        echo         sdkmanager "ndk;!NDK_VER!"
        exit /b 2
    )
    echo [..] Running sdkmanager to install ndk;!NDK_VER! ...
    call "!SDKMAN!" "ndk;!NDK_VER!"
    if errorlevel 1 (
        echo [!] sdkmanager failed to install the NDK. See messages above.
        exit /b 2
    )
    set "HAS_NDK=0"
    for /d %%N in ("%SDK%\ndk\*") do set "HAS_NDK=1"
    if "!HAS_NDK!"=="0" (
        echo [!] NDK installation finished but no NDK directory was found.
        exit /b 2
    )
)
if "!HAS_NDK!"=="1" echo [OK] NDK present in SDK.
echo.

rem ===== 2f. Model assets (from the model-gigaam-v4 GitHub release) =====
rem Model files are not in git; download-model.sh fetches them from the
rem Fluffy model-gigaam-v4 release with SHA-256 checks. On Windows that needs
rem Git Bash (bash on PATH); section 2d above covers the AARs.
set "MODEL_DIR=%ROOT%app\src\main\assets\models\gigaam-v4"
if not exist "%MODEL_DIR%\encoder.int8.onnx" (
  echo [..] Model assets missing - fetching via download-model.sh ...
  where bash >nul 2>&1
  if not errorlevel 1 (
    bash "%ROOT%scripts\download-model.sh"
  ) else (
    echo [!] Model files not found in %MODEL_DIR%.
    echo     Install Git for Windows ^(for bash^) or download the model-gigaam-v4
    echo     release assets from https://github.com/shaeply/fluffy-voice/releases manually.
    exit /b 2
  )
)
if not exist "%MODEL_DIR%\encoder.int8.onnx" (
  echo [!] Model assets still missing after the download attempt - see messages above.
  exit /b 2
)
echo [OK] Model assets present.
echo.

rem ===== 3. Stop daemons and clean project-local build state =====
cd /d "%ROOT%"
echo [..] Stopping Gradle daemons ...
call "%ROOT%gradlew.bat" --stop >nul 2>&1

rem Clean project-local caches and outputs (these live under the project, no admin needed).
rmdir /s /q "%ROOT%.gradle" 2>nul
rmdir /s /q "%ROOT%build" 2>nul
rmdir /s /q "%ROOT%app\build" 2>nul
rmdir /s /q "%ROOT%product-ui\build" 2>nul
echo [OK] Project build dirs cleaned.
echo.

rem ===== 4. Build =====
echo [..] gradlew.bat :app:%TASK%
echo.
"%ROOT%gradlew.bat" :app:%TASK%
set "RC=!errorlevel!"
echo.

rem ===== 5. Check APK - fail loudly if missing =====
set "APK="
for /r "%ROOT%app\build\outputs\apk" %%F in (*.apk) do (
  if not defined APK set "APK=%%F"
)
if not defined APK (
  echo ======================================================
  echo   [!] Build produced no APK
  echo   (Gradle code: !RC!) - see log above.
  echo   Tip: run the same command with: --stacktrace
  echo ======================================================
  exit /b 1
)
echo [OK] APK: %APK%
echo.
echo ======================================================
echo   DONE: %APK%
echo ======================================================
exit /b 0
