/*
 * Child-side execution of the staged post-root script, and parked-holder semantics.
 * Clean-room MIT implementation for VivoRoot (replaces upstream ksu.c).
 */
#include "wacom.h"

int stage_run_script(const char *script_path)
{
    if (!script_path || !*script_path) return -1;
    int kw = fork();

    if (kw < 0) return -1;
    if (kw == 0) {
        extern char **environ;
        char *const av[] = { (char *)"sh", (char *)script_path, NULL };

        execve("/system/bin/sh", av, environ);
        _exit(127);
    }
    int st = 0;

    while (waitpid(kw, &st, 0) < 0) {
        if (errno != EINTR) return -1;
    }
    if (WIFEXITED(st)) return WEXITSTATUS(st);
    return -2;
}

/* Never return: holds patched cred / kernel references until the next reboot. */
void stage_park_forever(void)
{
    for (;;) pause();
}
