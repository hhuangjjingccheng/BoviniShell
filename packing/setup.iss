; ============================================================
; BoviniShell Inno Setup 安装脚本
; 将 jpackage 生成的 app-image 打包为单个 setup.exe
; 使用方法: iscc packing\setup.iss
; 下载 Inno Setup: https://jrsoftware.org/isdl.php
; ============================================================

#define AppName       "BoviniShell"
#define AppVersion    "1.0.0"
#define AppPublisher  "JGL"
#define AppURL        "https://github.com/your-org/BoviniShell"
#define AppExeName    "BoviniShell.exe"
#define AppSourceDir  "..\target\pkg\BoviniShell"

[Setup]
AppId={{8A7B3C2D-1E5F-4A6B-9C0D-3E8F1A2B4C6D}
AppName={#AppName}
AppVersion={#AppVersion}
AppPublisher={#AppPublisher}
AppPublisherURL={#AppURL}
AppSupportURL={#AppURL}
AppUpdatesURL={#AppURL}
DefaultDirName={autopf}\{#AppName}
DefaultGroupName={#AppName}
AllowNoIcons=yes
OutputDir=..\target\pkg
OutputBaseFilename={#AppName}-{#AppVersion}-setup
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
; 指定安装程序图标（可选，需要 .ico 文件）
; SetupIconFile=..\src\main\resources\icon\app\bovinishell.ico
UninstallDisplayIcon={app}\{#AppExeName}

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
; 将整个 app-image 目录打包进安装程序
Source: "{#AppSourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\{#AppName}";                     Filename: "{app}\{#AppExeName}"
Name: "{group}\{cm:UninstallProgram,{#AppName}}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#AppName}";               Filename: "{app}\{#AppExeName}"; Tasks: desktopicon

[Run]
Filename: "{app}\{#AppExeName}"; Description: "{cm:LaunchProgram,{#StringChange(AppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent
