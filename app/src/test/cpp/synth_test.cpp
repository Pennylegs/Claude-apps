// Desktop test for the synth. Build & run:
//   g++ -O2 -std=c++17 -I app/src/main/cpp app/src/test/cpp/synth_test.cpp -o /tmp/synth_test && /tmp/synth_test out.wav
#include <chrono>
#include <cmath>
#include <cstdio>
#include <vector>

#include "gurdy_synth.h"

using gurdy::Synth;

static int failures = 0;
#define CHECK(cond, ...) do { if (!(cond)) { std::printf("FAIL: " __VA_ARGS__); std::printf("\n"); failures++; } } while (0)

static float hz(float midi) { return 440.f * std::pow(2.f, (midi - 69.f) / 12.f); }

int main(int argc, char** argv) {
    const float sr = 48000;
    const int block = 192;
    Synth s(sr);
    std::vector<float> buf(block), all;
    int64_t t = 0;
    const int64_t blockNs = int64_t(block / sr * 1e9);
    float quietPeak = 0, peak = 0, buzzAtNormal = 0, buzzAtCoup = 0, coastLevel = 0, flyLevel = 0;
    bool bad = false;
    const int mel[] = {67, 69, 71, 72, 74, 72, 71, 69};

    auto run = [&](float seconds, auto&& each) {
        int blocks = int(seconds * sr / block);
        for (int b = 0; b < blocks; b++) {
            each(b * block / sr);
            s.render(buf.data(), block, t);
            t += blockNs;
            for (float v : buf) {
                if (!std::isfinite(v)) bad = true;
                peak = std::max(peak, std::fabs(v));
                all.push_back(v);
            }
        }
    };

    // 1. no cranking -> silence
    run(0.5f, [&](float) {});
    for (float v : all) quietPeak = std::max(quietPeak, std::fabs(v));
    // 2. hand crank at 1 rev/s playing a tune, with triad harmony from 3 s
    s.touching = true;
    run(4.5f, [&](float sec) {
        s.fingerSpeed = 1.0f;
        s.lastMoveNanos = t;
        int m = mel[int(sec * 2) % 8];
        s.melodyHz[0] = hz(m); s.melodyHz[1] = hz(m - 3); s.melodyHz[2] = hz(m - 7);
        s.melodyCount = sec > 3 ? 3 : 1;
        if (sec > 2 && sec < 2.5) buzzAtNormal = std::max(buzzAtNormal, s.buzz.load());
    });
    // 3. coups: fast spin bursts -> dog buzzes
    run(1.0f, [&](float sec) {
        s.fingerSpeed = (int(sec * 4) % 2) ? 2.2f : 1.0f;
        s.lastMoveNanos = t;
        buzzAtCoup = std::max(buzzAtCoup, s.buzz.load());
    });
    // 4. let go in Hand mode: coasts to silence within ~3 s
    s.touching = false;
    run(3.0f, [&](float) {});
    coastLevel = s.level;
    // 5. Flywheel: flick then let go -> still singing 3 s later
    s.crankMode = gurdy::kFlywheel;
    s.touching = true;
    run(0.5f, [&](float) { s.fingerSpeed = 1.6f; s.lastMoveNanos = t; });
    s.touching = false;
    run(3.0f, [&](float) {});
    flyLevel = s.level;
    // 6. Auto mode keeps playing without touch
    s.crankMode = gurdy::kAuto;
    run(1.0f, [&](float) {});
    float autoSpeed = s.wheelSpeed;

    // performance: how much faster than real time?
    auto c0 = std::chrono::steady_clock::now();
    for (int i = 0; i < 2000; i++) s.render(buf.data(), block, t);
    double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - c0).count();
    double rt = (2000.0 * block / sr) / secs;

    std::printf("quietPeak=%.5f peak=%.3f buzz(normal)=%.2f buzz(coup)=%.2f coastLevel=%.3f flywheelLevel=%.2f autoSpeed=%.2f realtime x%.0f\n",
                quietPeak, peak, buzzAtNormal, buzzAtCoup, coastLevel, flyLevel, autoSpeed, rt);
    CHECK(!bad, "non-finite samples");
    CHECK(quietPeak < 1e-4f, "sound without cranking");
    CHECK(peak > 0.2f && peak < 1.0f, "peak level %f", peak);
    CHECK(buzzAtNormal < 0.01f, "buzzes at normal speed");
    CHECK(buzzAtCoup > 0.4f, "no buzz on coups");
    CHECK(coastLevel < 0.05f, "hand mode did not stop");
    CHECK(flyLevel > 0.2f, "flywheel stopped too soon");
    CHECK(std::fabs(autoSpeed - 1.0f) < 0.05f, "auto crank speed %f", autoSpeed);
    CHECK(rt > 20, "too slow: x%.1f realtime", rt);

    if (argc > 1) {  // write a WAV to listen to
        FILE* f = std::fopen(argv[1], "wb");
        int n = int(all.size()), bytes = n * 2, rate = int(sr), br = rate * 2, v32;
        short v16;
        std::fwrite("RIFF", 1, 4, f); v32 = 36 + bytes; std::fwrite(&v32, 4, 1, f);
        std::fwrite("WAVEfmt ", 1, 8, f); v32 = 16; std::fwrite(&v32, 4, 1, f);
        v16 = 1; std::fwrite(&v16, 2, 1, f); std::fwrite(&v16, 2, 1, f);
        std::fwrite(&rate, 4, 1, f); std::fwrite(&br, 4, 1, f);
        v16 = 2; std::fwrite(&v16, 2, 1, f); v16 = 16; std::fwrite(&v16, 2, 1, f);
        std::fwrite("data", 1, 4, f); std::fwrite(&bytes, 4, 1, f);
        for (float v : all) { short x = short(std::max(-1.f, std::min(1.f, v)) * 32767); std::fwrite(&x, 2, 1, f); }
        std::fclose(f);
    }
    std::printf(failures ? "SYNTH TEST FAILED\n" : "SYNTH TEST OK\n");
    return failures ? 1 : 0;
}
