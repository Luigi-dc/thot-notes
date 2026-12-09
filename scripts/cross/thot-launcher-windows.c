/* Thot.exe: starts the bundled Java without a console window. */
#include <windows.h>
#include <shlwapi.h>
#include <stdio.h>

int WINAPI wWinMain(HINSTANCE instance, HINSTANCE previous, PWSTR arguments, int show) {
    wchar_t home[MAX_PATH];
    GetModuleFileNameW(NULL, home, MAX_PATH);
    PathRemoveFileSpecW(home);

    wchar_t command[4 * MAX_PATH + 4096];
    _snwprintf(command, sizeof(command) / sizeof(wchar_t),
        L"\"%ls\\runtime\\bin\\javaw.exe\" --module-path \"%ls\\javafx\""
        L" --add-modules javafx.controls -cp \"%ls\\lib\\*\""
        L" -Dprism.lcdtext=false -Dfile.encoding=UTF-8 app.thot.desktop.DesktopLauncher %ls",
        home, home, home, arguments);

    STARTUPINFOW startup = {sizeof(startup)};
    PROCESS_INFORMATION process;
    if (!CreateProcessW(NULL, command, NULL, NULL, FALSE, 0, NULL, home, &startup, &process)) {
        MessageBoxW(NULL, L"Thot could not start its Java runtime.", L"Thot", MB_ICONERROR);
        return 1;
    }
    CloseHandle(process.hThread);
    CloseHandle(process.hProcess);
    return 0;
}
