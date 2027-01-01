#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <math.h>
#include "tinyasr.h"

int main(int argc, char **argv) {
    char err[512] = "";
    printf("tinyasr_version=%u\n", tinyasr_version());
    tinyasr_models *m = tinyasr_load_file(argv[1], argv[2], err, sizeof err);
    if (!m) { printf("LOAD_FAIL: %s\n", err); return 1; }
    printf("loaded, langs:");
    for (uint32_t i = 0; i < tinyasr_lang_count(m); i++) printf(" %s", tinyasr_lang(m, i));
    printf("\n");
    tinyasr_set_threads(m, 2);
    tinyasr_session *s = tinyasr_session_new(m, argv[3], NULL, 0, 0, err, sizeof err);
    if (!s) { printf("SESSION_FAIL: %s\n", err); return 1; }
    /* 2 seconds of silence, then 1s of 220Hz tone at low volume: should not crash */
    float buf[1600];
    for (int chunk = 0; chunk < 20; chunk++) {
        memset(buf, 0, sizeof buf);
        const char *ev = tinyasr_session_push(s, buf, 1600);
        if (ev && strcmp(ev, "[]")) printf("silence events: %s\n", ev);
    }
    for (int chunk = 0; chunk < 10; chunk++) {
        for (int i = 0; i < 1600; i++)
            buf[i] = 0.1f * sinf(2 * 3.14159f * 220 * (chunk * 1600 + i) / 16000.0f);
        const char *ev = tinyasr_session_push(s, buf, 1600);
        if (ev && strcmp(ev, "[]")) printf("tone events: %s\n", ev);
    }
    printf("finish: %s\n", tinyasr_session_finish(s));
    tinyasr_session_free(s);
    tinyasr_free(m);
    printf("TEST_OK\n");
    return 0;
}
