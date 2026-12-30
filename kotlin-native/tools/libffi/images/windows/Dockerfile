# escape=`
# Windows is picky about host and container OS versions. Recommendation:
# Use "LTSC" releases for both.
# https://learn.microsoft.com/en-us/virtualization/windowscontainers/deploy-containers/version-compatibility
# https://cloud.google.com/kubernetes-engine/docs/how-to/creating-a-cluster-windows#choose_your_windows_server_node_image
#
# **Important**: vs_buildtools.exe can silently do nothing or exit with 3010 (reboot required)
# when running inside Docker, so we verify VsDevCmd.bat exists after installation.
ARG WINDOWS_VERSION=servercore:ltsc2022
FROM mcr.microsoft.com/windows/${WINDOWS_VERSION}

SHELL ["powershell", "-Command", "$ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue';"]

# Install Visual Studio 2022 Build Tools with minimal x64 C++ components.
#   - Docker installation: https://learn.microsoft.com/en-us/visualstudio/install/build-tools-container?view=vs-2022
#   - Component IDs:       https://learn.microsoft.com/en-us/visualstudio/install/workload-component-id-vs-build-tools?view=vs-2022
RUN [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; `
    New-Item -ItemType Directory -Force -Path C:\TEMP | Out-Null; `
    Invoke-WebRequest -Uri https://aka.ms/vs/17/release/vs_buildtools.exe -OutFile C:\TEMP\vs_buildtools.exe; `
    $p = Start-Process -FilePath C:\TEMP\vs_buildtools.exe -Wait -PassThru -ArgumentList @( `
        '--quiet', '--wait', '--norestart', '--nocache', `
        '--installPath', 'C:\BuildTools', `
        '--add', 'Microsoft.VisualStudio.Component.VC.CoreBuildTools', `
        '--add', 'Microsoft.VisualStudio.Component.VC.Tools.x86.x64', `
        '--add', 'Microsoft.VisualStudio.Component.Windows11SDK.22621' `
    ); `
    if ($p.ExitCode -notin 0, 3010) { throw "vs_buildtools.exe failed with exit code $($p.ExitCode)" }; `
    if ($err = Get-ChildItem $Env:TEMP -Filter dd_setup_*_errors.log | Where-Object Length -gt 0 | Get-Content) { throw $err }; `
    if (-not (Test-Path 'C:\BuildTools\Common7\Tools\VsDevCmd.bat')) { throw 'VsDevCmd.bat not found after installation' }; `
    Remove-Item -Recurse -Force C:\TEMP

# Install Python 3 directly without Chocolatey.
ARG PYTHON_VERSION=3.12.10
RUN [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; `
    Invoke-WebRequest -Uri "https://www.python.org/ftp/python/$Env:PYTHON_VERSION/python-$Env:PYTHON_VERSION-amd64.exe" -OutFile C:\python-installer.exe; `
    $p = Start-Process -FilePath C:\python-installer.exe -Wait -PassThru -ArgumentList @( `
        '/quiet', 'InstallAllUsers=1', 'PrependPath=1', 'Include_test=0', 'Include_doc=0', 'Include_tcltk=0', 'Include_pip=0' `
    ); `
    if ($p.ExitCode -ne 0) { throw "Python installer failed with exit code $($p.ExitCode)" }; `
    Remove-Item -Force C:\python-installer.exe

WORKDIR C:\build

COPY package.py manifests.py ./

RUN New-Item -ItemType Directory -Force -Path C:\output | Out-Null

ENTRYPOINT ["python", "package.py", "--output-dir", "C:\\output", "--vsdevcmd", "C:\\BuildTools\\Common7\\Tools\\VsDevCmd.bat"]
