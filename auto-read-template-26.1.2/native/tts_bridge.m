#import <AppKit/AppKit.h>
#import <Foundation/Foundation.h>
#include <stdio.h>
#include <string.h>
#include <stdlib.h>

int main() {
    @autoreleasepool {
        NSSpeechSynthesizer *synth = [[NSSpeechSynthesizer alloc] init];
        [synth setVolume:1.0];
        [synth startSpeakingString:@" "];
        char line[4096];

        while (fgets(line, sizeof(line), stdin)) {
            size_t len = strlen(line);
            while (len > 0 && (line[len - 1] == '\n' || line[len - 1] == '\r'))
                line[--len] = '\0';

            if (len == 0) continue;

            if (line[0] == '@') {
                if (len > 4 && line[1] == 'v' && line[2] == 'o'
                          && line[3] == 'l' && line[4] == ':') {
                    float vol = atof(line + 5) / 100.0;
                    [synth setVolume:vol];
                } else if (len > 6 && line[1] == 'r' && line[2] == 'a'
                          && line[3] == 't' && line[4] == 'e'
                          && line[5] == ':') {
                    float rate = atof(line + 6);
                    [synth setRate:rate];
                }
                continue;
            }

            [synth stopSpeaking];
            while ([synth isSpeaking]) {
                [[NSRunLoop currentRunLoop]
                    runMode:NSDefaultRunLoopMode
                 beforeDate:[NSDate dateWithTimeIntervalSinceNow:0.01]];
            }
            NSString *nsLine = [[NSString alloc] initWithUTF8String:line];
            [synth startSpeakingString:nsLine];
        }

        [synth stopSpeaking];
    }
    return 0;
}
