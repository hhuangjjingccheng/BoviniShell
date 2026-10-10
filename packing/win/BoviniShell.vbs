' ==============================================================================
' BoviniShell Windows 静默启动器 (无黑框控制台)
' 自动识别 javaHome、JAVA_HOME 或 Windows 系统安装的 Java 21+
' ==============================================================================
Option Explicit

Dim fso, shell, appData, userProfile, configPath, jarPath, currentDir, targetJava
Set fso = CreateObject("Scripting.FileSystemObject")
Set shell = CreateObject("WScript.Shell")

currentDir = fso.GetParentFolderName(WScript.ScriptFullName)
jarPath = currentDir & "\BoviniShell-1.0.0-fat.jar"
If Not fso.FileExists(jarPath) Then
    jarPath = currentDir & "\..\..\target\BoviniShell-1.0.0-fat.jar"
End If

appData = shell.ExpandEnvironmentStrings("%APPDATA%")
configPath = appData & "\BoviniShell\app_config.json"
If Not fso.FileExists(configPath) Then
    userProfile = shell.ExpandEnvironmentStrings("%USERPROFILE%")
    configPath = userProfile & "\.bovinishell\app_config.json"
End If
targetJava = ""

' 1. 读取 javaHome
If fso.FileExists(configPath) Then
    Dim ts, content, re, matches
    Set ts = fso.OpenTextFile(configPath, 1)
    content = ts.ReadAll
    ts.Close
    
    Set re = New RegExp
    re.Pattern = """javaHome""\s*:\s*""([^""]+)"""
    re.IgnoreCase = True
    Set matches = re.Execute(content)
    If matches.Count > 0 Then
        Dim customPath
        customPath = matches(0).SubMatches(0)
        If fso.FileExists(customPath & "\bin\javaw.exe") Then
            targetJava = customPath & "\bin\javaw.exe"
        ElseIf fso.FileExists(customPath & "\bin\java.exe") Then
            targetJava = customPath & "\bin\java.exe"
        End If
    End If
End If

' 2. 检查系统环境变量 JAVA_HOME
If targetJava = "" Then
    Dim envJavaHome
    envJavaHome = shell.ExpandEnvironmentStrings("%JAVA_HOME%")
    If envJavaHome <> "%JAVA_HOME%" And envJavaHome <> "" Then
        If fso.FileExists(envJavaHome & "\bin\javaw.exe") Then
            targetJava = envJavaHome & "\bin\javaw.exe"
        End If
    End If
End If

' 3. 扫描常见 Windows 安装路径
If targetJava = "" Then
    Dim scanRoots, rootPath, folder, subFolder
    scanRoots = Array("C:\Program Files\Eclipse Adoptium", "C:\Program Files\Java", "C:\Program Files\Microsoft", "C:\Program Files\Amazon Corretto", "C:\Program Files\Zulu")
    Dim i
    For i = 0 To UBound(scanRoots)
        rootPath = scanRoots(i)
        If fso.FolderExists(rootPath) Then
            Set folder = fso.GetFolder(rootPath)
            For Each subFolder in folder.SubFolders
                If InStr(1, subFolder.Name, "21", 1) > 0 Or InStr(1, subFolder.Name, "22", 1) > 0 Or InStr(1, subFolder.Name, "23", 1) > 0 Then
                    If fso.FileExists(subFolder.Path & "\bin\javaw.exe") Then
                        targetJava = subFolder.Path & "\bin\javaw.exe"
                        Exit For
                    End If
                End If
            Next
        End If
        If targetJava <> "" Then Exit For
    Next
End If

' 4. 检查 PATH 中的 javaw.exe
If targetJava = "" Then
    On Error Resume Next
    Dim execObj, outLine
    Set execObj = shell.Exec("where.exe javaw.exe")
    If Not execObj Is Nothing Then
        outLine = execObj.StdOut.ReadLine()
        If fso.FileExists(outLine) Then
            targetJava = outLine
        End If
    End If
    On Error GoTo 0
End If

' 5. 执行启动或弹窗提示
If targetJava <> "" Then
    Dim cmdLine
    cmdLine = """" & targetJava & """ -XX:+UseSerialGC -Xms24m -Xmx512m -XX:MinHeapFreeRatio=15 -XX:MaxHeapFreeRatio=40 -XX:-ShrinkHeapInSteps -Xss384k -XX:CICompilerCount=2 -jar """ & jarPath & """"
    shell.Run cmdLine, 0, False
Else
    Dim btn
    btn = MsgBox("BoviniShell 需要 Java 21 或更高版本的运行环境。" & vbCrLf & vbCrLf & _
                 "当前系统中未检测到可用的 Java 21+（推荐 Eclipse Adoptium Temurin 21）。" & vbCrLf & vbCrLf & _
                 "是否立即打开浏览器前往下载页面？", _
                 vbYesNo + vbCritical, "BoviniShell - 缺少 Java 21 运行环境")
    If btn = vbYes Then
        shell.Run "https://adoptium.net/temurin/releases/?version=21"
    End If
End If
