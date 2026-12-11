; NutPlayer Windows 版のインストーラ（docs/adr/0053）。
;
; **中身は自分で作らない。** Compose の `createDistributable` が出す
; 「JRE 同梱のアプリ一式」をそのまま包むだけ。
; jpackage の exe / msi を使わないのは決定2 を参照。
;
; Gradle から呼ぶ:
;   ISCC.exe /DAppVersion=1.0.0 /DAppDir=<app-image> /DOutputDir=<out> NutPlayer.iss
;
; 手で叩くこともできるが、**版と入力元を渡し忘れると古いものが混ざる**ので
; 通常は `./gradlew :desktopApp:packageInstaller` を使うこと。

#ifndef AppVersion
  #error AppVersion を /DAppVersion=… で渡すこと
#endif
#ifndef AppDir
  #error AppDir を /DAppDir=… で渡すこと（createDistributable の出力）
#endif
#ifndef OutputDir
  #define OutputDir "."
#endif
#ifndef LicenseFile
  #error LicenseFile を /DLicenseFile=… で渡すこと（writeInstallerLicense の出力）
#endif
#ifndef NoticesFile
  #error NoticesFile を /DNoticesFile=… で渡すこと（THIRD-PARTY-NOTICES.md）
#endif

[Setup]
; **この GUID は永久に変えない。** 変えると Windows から見て別のアプリになり、
; 古い版が残ったまま二重にインストールされる。
AppId={{ACFBBF14-D837-41C9-BBCC-36BF2EAFC80E}
AppName=NutPlayer
AppVersion={#AppVersion}
AppVerName=NutPlayer {#AppVersion}
AppPublisher=MixedNuts
AppCopyright=Copyright (C) 2026 MixedNuts

; 関連付けを触るので、シェルへ変更を知らせる（docs/adr/0079 決定8）。
; **アンインストールで戻す**ために必要。
ChangesAssociations=yes

; **同意画面に出す文面**（docs/adr/0074 決定3）。
; LICENSE と THIRD-PARTY-NOTICES.md を束ねたもので、Gradle の
; `writeInstallerLicense` が作る。**手で書いた写しを置かない。**
LicenseFile={#LicenseFile}
VersionInfoVersion={#AppVersion}

; **ユーザー単位で入れる**（docs/adr/0053 決定5）。
; 管理者権限が要らないので UAC が出ず、後のオンライン更新も昇格なしで置き換えられる。
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog

; **`{localappdata}\NutPlayer` にしないこと。** そこはアプリのデータ置き場で、
; `session.json` と `audio/`（数 GB になりうる）が入っている。
; 同じ場所へプログラムを入れると、アンインストールの巻き添えでデータが消える。
DefaultDirName={localappdata}\Programs\NutPlayer
DefaultGroupName=NutPlayer
DisableProgramGroupPage=yes

; 64bit 専用。同梱している JRE も nutaudio.dll も x64。
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible

; **更新時に実行中なら閉じてもらう。** 掴まれたままだと置き換えに失敗する。
; 特に nutaudio.dll は起動中に差し替えられない。
CloseApplications=yes
RestartApplications=no

OutputDir={#OutputDir}
OutputBaseFilename=NutPlayer_v{#AppVersion}_setup
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
UninstallDisplayName=NutPlayer {#AppVersion}
UninstallDisplayIcon={app}\NutPlayer.exe

; **Android 版と同じアイコン**（`IconFromAndroid.java` で起こしたもの）。
; インストーラ自身の見た目にも使う。
SetupIconFile=NutPlayer.ico

[Languages]
Name: "japanese"; MessagesFile: "compiler:Languages\Japanese.isl"

[Tasks]
Name: "desktopicon"; Description: "デスクトップにショートカットを作る"; GroupDescription: "追加のタスク:"; Flags: unchecked

; 音楽ファイルの既定アプリになる（docs/adr/0079 決定8）。
;
; **既定で外す。** 既定のアプリを黙って奪わない。
; 対象は Windows で鳴る3つだけ（docs/adr/0070 決定10）。
; **.m4a は入れない** — miniaudio で鳴らないものの既定になってはいけない。
Name: "associate"; Description: "音楽ファイル（.flac / .mp3 / .wav）を NutPlayer で開く"; GroupDescription: "追加のタスク:"; Flags: unchecked

[Files]
; アプリ一式（NutPlayer.exe / app/ / runtime/）をまるごと。
; **runtime/ が同梱の JRE**。利用者に Java を入れさせない。
Source: "{#AppDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

; ライセンスと第三者成果物の告知（docs/adr/0074 決定3）。
; **入れた人が後から読める場所に置く。** 同意画面は一度しか出ない。
; 同梱 JRE（GPLv2 + Classpath Exception）の文面は jpackage が
; `runtime\legal\` へ置いており、上の行がまるごと取り込んでいる。
Source: "{#LicenseFile}"; DestDir: "{app}"; DestName: "LICENSE.txt"; Flags: ignoreversion
Source: "{#NoticesFile}"; DestDir: "{app}"; DestName: "THIRD-PARTY-NOTICES.md"; Flags: ignoreversion

[Registry]
; 音楽ファイルの関連付け（docs/adr/0079 決定8）。**"associate" を選んだときだけ。**
;
; **HKCU に書く。** ユーザー単位でインストールするので（docs/adr/0053 決定5）、
; HKLM には書けないし書くべきでもない。
;
; uninsdeletekey / uninsdeletevalue を付けて、**アンインストールで消える**ようにする。
Root: HKCU; Subkey: "Software\Classes\NutPlayer.Audio"; ValueType: string; ValueName: ""; ValueData: "音楽ファイル"; Flags: uninsdeletekey; Tasks: associate
Root: HKCU; Subkey: "Software\Classes\NutPlayer.Audio\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: "{app}\NutPlayer.exe,0"; Flags: uninsdeletekey; Tasks: associate
; **引数は "%1" で渡す。** 括らないと空白を含むパスが分かれて届く。
Root: HKCU; Subkey: "Software\Classes\NutPlayer.Audio\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\NutPlayer.exe"" ""%1"""; Flags: uninsdeletekey; Tasks: associate

; 「プログラムから開く」に出す（既定にしなくても選べるようにする）。
Root: HKCU; Subkey: "Software\Classes\.flac\OpenWithProgids"; ValueType: string; ValueName: "NutPlayer.Audio"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associate
Root: HKCU; Subkey: "Software\Classes\.mp3\OpenWithProgids"; ValueType: string; ValueName: "NutPlayer.Audio"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associate
Root: HKCU; Subkey: "Software\Classes\.wav\OpenWithProgids"; ValueType: string; ValueName: "NutPlayer.Audio"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associate

; アプリとして名乗る（「既定のアプリ」の一覧に出るため）。
Root: HKCU; Subkey: "Software\NutPlayer\Capabilities"; ValueType: string; ValueName: "ApplicationName"; ValueData: "NutPlayer"; Flags: uninsdeletekey; Tasks: associate
Root: HKCU; Subkey: "Software\NutPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".flac"; ValueData: "NutPlayer.Audio"; Flags: uninsdeletevalue; Tasks: associate
Root: HKCU; Subkey: "Software\NutPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mp3"; ValueData: "NutPlayer.Audio"; Flags: uninsdeletevalue; Tasks: associate
Root: HKCU; Subkey: "Software\NutPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".wav"; ValueData: "NutPlayer.Audio"; Flags: uninsdeletevalue; Tasks: associate
Root: HKCU; Subkey: "Software\RegisteredApplications"; ValueType: string; ValueName: "NutPlayer"; ValueData: "Software\NutPlayer\Capabilities"; Flags: uninsdeletevalue; Tasks: associate

[Icons]
Name: "{group}\NutPlayer"; Filename: "{app}\NutPlayer.exe"
Name: "{group}\NutPlayer をアンインストール"; Filename: "{uninstallexe}"
Name: "{group}\ライセンス"; Filename: "{app}\LICENSE.txt"
Name: "{autodesktop}\NutPlayer"; Filename: "{app}\NutPlayer.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\NutPlayer.exe"; Description: "NutPlayer を起動する"; Flags: nowait postinstall skipifsilent

; **アプリ自身が更新するときの導線**（docs/adr/0054）。
; `/SILENT` では上の行が `skipifsilent` で飛ぶので、明示的に頼まれたときだけ開き直す。
;
;   NutPlayer_v1.2.0_setup.exe /SILENT /NORESTART /relaunch=1
;
; **既定では開き直さない。** 手でサイレント実行した人にとっては
; 勝手に起動されるほうが困る。
Filename: "{app}\NutPlayer.exe"; Flags: nowait; Check: WantsRelaunch

[UninstallDelete]
; 消すのはプログラムの置き場だけ。**設定とキャッシュ
; （`{localappdata}\NutPlayer`）には触らない**（docs/adr/0053 決定6）。
; 入れ直すたびに 82GB のライブラリを落とし直させる方が害が大きい。
Type: dirifempty; Name: "{app}"

[Code]
{ `/relaunch=1` が渡されたか。アプリからの更新だけが渡す（docs/adr/0054）。 }
function WantsRelaunch: Boolean;
begin
  Result := ExpandConstant('{param:relaunch|0}') = '1';
end;
