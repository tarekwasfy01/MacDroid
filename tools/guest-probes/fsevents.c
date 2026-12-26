// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
// Disposable FSEvents diagnostics. Compile on macOS with CoreServices and CoreFoundation.
#include <CoreServices/CoreServices.h>
#include <CoreFoundation/CoreFoundation.h>
#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

static void raw_device_probe(void) {
    // Darwin FSEVENTS_CLONE uses a pointer to the returned descriptor.
    struct clone_args { int8_t *events; int32_t count; int32_t depth; int32_t *fd; };
    int8_t events[32];
    memset(events, -1, sizeof(events));
    events[0] = 0;
    int32_t watcher = -1;
    struct clone_args args = { events, sizeof(events), 8, &watcher };
    int device = open("/dev/fsevents", O_RDONLY);
    if (device < 0) { printf("deviceOpen=no errno=%d (%s)\n", errno, strerror(errno)); return; }
    errno = 0;
    int rc = ioctl(device, 0x80187301UL, &args);
    int error = errno;
    printf("deviceOpen=yes clone=%d errno=%d watcher=%s\n", rc, error, watcher >= 0 ? "yes" : "no");
    if (rc == 0 && watcher >= 0) {
        uint64_t id = 0;
        errno = 0;
        rc = ioctl(watcher, 0x40087367UL, &id);
        error = errno;
        printf("currentIdRc=%d errno=%d id=%llu\n", rc, error, (unsigned long long)id);
        close(watcher);
    }
    close(device);
}

static void callback(ConstFSEventStreamRef stream, void *info, size_t count,
                     void *paths, const FSEventStreamEventFlags flags[],
                     const FSEventStreamEventId ids[]) {
    (void)stream; (void)paths; (void)flags; (void)ids;
    if (count) *(int *)info = 1;
}

static int stream_probe(const char *base, FSEventStreamCreateFlags flags) {
    char dir[1024], file[1056];
    if (snprintf(dir, sizeof(dir), "%s/macdroid-fsevents-XXXXXX", base) >= (int)sizeof(dir) ||
        !mkdtemp(dir)) { perror("mkdtemp"); return 0; }
    CFStringRef path = CFStringCreateWithCString(NULL, dir, kCFStringEncodingUTF8);
    const void *values[] = {path};
    CFArrayRef paths = CFArrayCreate(NULL, values, 1, &kCFTypeArrayCallBacks);
    int received = 0;
    FSEventStreamContext context = {0, &received, NULL, NULL, NULL};
    errno = 0;
    FSEventStreamRef stream = FSEventStreamCreate(NULL, callback, &context, paths,
        kFSEventStreamEventIdSinceNow, 0.1, flags);
    int create_error = errno, started = 0, start_error = 0;
    if (stream) {
        FSEventStreamScheduleWithRunLoop(stream, CFRunLoopGetCurrent(), kCFRunLoopDefaultMode);
        errno = 0;
        started = FSEventStreamStart(stream);
        start_error = errno;
    }
    snprintf(file, sizeof(file), "%s/event", dir);
    if (started) {
        FILE *f = fopen(file, "w");
        if (f) { fputs("probe", f); fclose(f); }
        for (int i = 0; i < 30 && !received; ++i)
            CFRunLoopRunInMode(kCFRunLoopDefaultMode, 0.1, true);
        FSEventStreamStop(stream);
    }
    printf("base=%s flags=%u created=%s createErrno=%d started=%s startErrno=%d received=%s\n",
           base, (unsigned)flags, stream ? "yes" : "no", create_error,
           started ? "yes" : "no", start_error, received ? "yes" : "no");
    if (stream) { FSEventStreamInvalidate(stream); FSEventStreamRelease(stream); }
    CFRelease(paths);
    if (path) CFRelease(path);
    unlink(file);
    rmdir(dir);
    return started && received;
}

int main(void) {
    raw_device_probe();
    int ok = 0;
    const char *bases[] = {"/tmp", "/Users/darwin/MacDroid"};
    for (size_t i = 0; i < sizeof(bases) / sizeof(bases[0]); ++i) {
        ok += stream_probe(bases[i], kFSEventStreamCreateFlagNone);
        ok += stream_probe(bases[i], kFSEventStreamCreateFlagFileEvents);
    }
    return ok == 4 ? 0 : 1;
}
