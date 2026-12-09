; Per-user installer: no administrator rights, nothing outside the user's own folders.
Unicode true
!include "MUI2.nsh"

Name "Thot"
OutFile "${OUTPUT}"
InstallDir "$LOCALAPPDATA\Programs\Thot"
InstallDirRegKey HKCU "Software\Thot" "InstallDir"
RequestExecutionLevel user
SetCompressor /SOLID lzma
!define MUI_ICON "${SOURCE}\thot.ico"
!define MUI_UNICON "${SOURCE}\thot.ico"
!define MUI_FINISHPAGE_RUN "$INSTDIR\Thot.exe"

!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "Italian"
!insertmacro MUI_LANGUAGE "English"

!define UNINSTALL_KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\Thot"

Section
  ; An update must not leave the old version's JARs: all of lib\* is on the classpath, and
  ; Java would load whichever comes first.
  RMDir /r "$INSTDIR\lib"
  RMDir /r "$INSTDIR\javafx"
  RMDir /r "$INSTDIR\runtime"
  SetOutPath "$INSTDIR"
  File /r "${SOURCE}\*"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  CreateShortCut "$SMPROGRAMS\Thot.lnk" "$INSTDIR\Thot.exe"
  CreateShortCut "$DESKTOP\Thot.lnk" "$INSTDIR\Thot.exe"
  WriteRegStr HKCU "Software\Thot" "InstallDir" "$INSTDIR"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayName" "Thot"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayIcon" "$INSTDIR\Thot.exe"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" "NoModify" 1
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" "NoRepair" 1
SectionEnd

; Only what the installer put there: the user's notes are never in this folder.
Section "Uninstall"
  Delete "$SMPROGRAMS\Thot.lnk"
  Delete "$DESKTOP\Thot.lnk"
  RMDir /r "$INSTDIR"
  DeleteRegKey HKCU "${UNINSTALL_KEY}"
  DeleteRegKey HKCU "Software\Thot"
SectionEnd
