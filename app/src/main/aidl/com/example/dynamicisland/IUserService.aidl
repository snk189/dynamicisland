package com.example.dynamicisland;

/**
 * Runs inside a process started by Shizuku with the shell (ADB, uid 2000) identity.
 * 16777114 is the reserved "destroy" transaction id used by the Shizuku server.
 */
interface IUserService {
    void destroy() = 16777114;
    void exit() = 1;
    String runCommand(String command) = 2;
    String dumpUi() = 3;
}
