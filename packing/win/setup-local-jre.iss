; ============================================================
; BoviniShell Inno Setup 安装脚本 (依赖本机 JRE 模式)
; 仅打包 Fat JAR 与启动引导器，安装包体积仅 ~14MB
; ============================================================
#define AppName       "BoviniShell"
#define AppVersion    "1.0.0"
#define AppPublisher  "JGL"
#define AppURL        "https://github.com/your-org/BoviniShell"
#define AppExeName    "BoviniShell.vbs"
#define SourceDir     "..\target\dist\win"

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
OutputDir=..\target\dist\win
OutputBaseFilename={#AppName}-{#AppVersion}-windows-x64-setup
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
SetupIconFile=..\src\main\resources\icon\app\bovinishell.ico
UninstallDisplayIcon={app}\bovinishell.ico

[Languages]
Name: "chinesesimplified"; MessagesFile: "compiler:Languages\ChineseSimplified.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
Source: "{#SourceDir}\BoviniShell-1.0.0-fat.jar"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#SourceDir}\BoviniShell.vbs";           DestDir: "{app}"; Flags: ignoreversion
Source: "{#SourceDir}\BoviniShell.bat";           DestDir: "{app}"; Flags: ignoreversion
Source: "..\src\main\resources\icon\app\bovinishell.ico"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{group}\{#AppName}";                     Filename: "wscript.exe"; Parameters: """{app}\{#AppExeName}"""; IconFilename: "{app}\bovinishell.ico"
Name: "{group}\{cm:UninstallProgram,{#AppName}}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#AppName}";               Filename: "wscript.exe"; Parameters: """{app}\{#AppExeName}"""; IconFilename: "{app}\bovinishell.ico"; Tasks: desktopicon

[Run]
Filename: "wscript.exe"; Parameters: """{app}\{#AppExeName}"""; Description: "{cm:LaunchProgram,{#StringChange(AppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent
