// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
// Run inside macOS with clang -framework CoreServices -framework CoreFoundation.
#include <CoreServices/CoreServices.h>
#include <CoreFoundation/CoreFoundation.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>

static int received;
static void callback(ConstFSEventStreamRef stream, void *info, size_t count,
                     void *paths, const FSEventStreamEventFlags flags[],
                     const FSEventStreamEventId ids[]) {
    (void)stream; (void)info; (void)paths; (void)flags; (void)ids;
    if (count) received = 1;
}
int main(void) {
    char dir[] = "/tmp/macdroid-fsevents-XXXXXX";
    if (!mkdtemp(dir)) { perror("mkdtemp"); return 1; }
    CFStringRef path = CFStringCreateWithCString(NULL, dir, kCFStringEncodingUTF8);
    const void *values[] = {path};
    CFArrayRef paths = CFArrayCreate(NULL, values, 1, &kCFTypeArrayCallBacks);
    FSEventStreamRef stream = FSEventStreamCreate(NULL, callback, NULL, paths,
        kFSEventStreamEventIdSinceNow, 0.1, kFSEventStreamCreateFlagFileEvents);
    int started = 0;
    if (stream) {
        FSEventStreamScheduleWithRunLoop(stream, CFRunLoopGetCurrent(), kCFRunLoopDefaultMode);
        started = FSEventStreamStart(stream);
    }
    printf("streamCreated=%s\nstreamStarted=%s\n", stream ? "yes" : "no", started ? "yes" : "no");
    if (started) {
        char file[128];
        snprintf(file, sizeof(file), "%s/event", dir);
        FILE *f = fopen(file, "w");
        if (f) { fputs("probe", f); fclose(f); }
        for (int i = 0; i < 30 && !received; ++i)
            CFRunLoopRunInMode(kCFRunLoopDefaultMode, 0.1, true);
        unlink(file);
        printf("eventReceived=%s\n", received ? "yes" : "no");
        FSEventStreamStop(stream);
        FSEventStreamInvalidate(stream);
    }
    if (stream) FSEventStreamRelease(stream);
    CFRelease(paths);
    CFRelease(path);
    rmdir(dir);
    return started && received ? 0 : 1;
}
