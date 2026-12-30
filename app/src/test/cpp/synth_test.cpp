// Desktop test for the synth. Build & run:
//   g++ -O2 -std=c++17 -I app/src/main/cpp app/src/test/cpp/synth_test.cpp -o /tmp/synth_test && /tmp/synth_test
//   optional: /tmp/synth_test test.wav voice_tour.wav   (writes listenable WAVs)
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

#include "gurdy_synth.h"

using gurdy::Synth;

static int failures = 0;
#define CHECK(cond, ...) do { if (!(cond)) { std::printf("FAIL: " __VA_ARGS__); std::printf("\n"); failures++; } } while (0)

// renders stereo and returns the mid (L+R)/2 signal for the mono checks
static std::vector<float> gL(8192), gR(8192);
static void renderMid(Synth& s, float* out, int n, int64_t t) {
    s.render(gL.data(), gR.data(), n, t);
    for (int i = 0; i < n; i++) out[i] = 0.5f * (gL[i] + gR[i]);
}

static int presetIndex(const char* name) {
    for (int i = 0; i < gurdy::kPresetCount; i++) if (std::string(gurdy::kPresets[i].name) == name) return i;
    std::printf("no preset %s\n", name);
    std::exit(1);
}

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
            renderMid(s, buf.data(), block, t);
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
    for (int i = 0; i < 2000; i++) renderMid(s, buf.data(), block, t);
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

    // every voice: steady crank playing a tune with chords; check level balance and sanity
    std::printf("voice       rms    peak   buzz\n");
    float rmsMin = 1, rmsMax = 0;
    for (int pi = 0; pi < gurdy::kPresetCount; pi++) {
        Synth v(sr);
        v.preset = pi;
        v.touching = true;
        double sum = 0;
        long cnt = 0;
        float pk = 0, bz = 0;
        bool nonFinite = false;
        int64_t tt = 0;
        int blocks = int(4.0f * sr / block);
        for (int b = 0; b < blocks; b++) {
            float sec = b * block / sr;
            v.fingerSpeed = sec > 3.0f ? 2.2f : 1.0f;  // last second: coups
            v.lastMoveNanos = tt;
            int m = mel[int(sec * 3) % 8];
            v.melodyHz[0] = hz(m); v.melodyHz[1] = hz(m - 4);
            v.melodyCount = 2;
            renderMid(v, buf.data(), block, tt);
            tt += blockNs;
            for (float x : buf) {
                if (!std::isfinite(x)) nonFinite = true;
                pk = std::max(pk, std::fabs(x));
                if (sec > 0.5f && sec < 3.0f) { sum += double(x) * x; cnt++; }
            }
            if (sec > 3.1f) bz = std::max(bz, v.buzz.load());
        }
        float rms = float(std::sqrt(sum / cnt));
        rmsMin = std::min(rmsMin, rms);
        rmsMax = std::max(rmsMax, rms);
        std::printf("%-10s %.3f  %.3f  %.2f\n", gurdy::kPresets[pi].name, rms, pk, bz);
        CHECK(!nonFinite, "%s: non-finite samples", gurdy::kPresets[pi].name);
        CHECK(pk < 1.0f, "%s: clips", gurdy::kPresets[pi].name);
        CHECK(rms > 0.12f && rms < 0.4f, "%s: level %.3f out of range", gurdy::kPresets[pi].name, rms);
        CHECK((gurdy::kPresets[pi].buzz > 0) == (bz > 0.3f), "%s: buzz %.2f", gurdy::kPresets[pi].name, bz);
        // no crank: silent apart from key clicks
        Synth q(sr);
        q.preset = pi;
        float qp = 0;
        for (int b = 0; b < 100; b++) { renderMid(q, buf.data(), block, 0); for (float x : buf) qp = std::max(qp, std::fabs(x)); }
        CHECK(qp < 1e-3f, "%s: sound without cranking (%.4f)", gurdy::kPresets[pi].name, qp);
    }
    CHECK(rmsMax / rmsMin < 1.6f, "voices unbalanced: %.3f..%.3f", rmsMin, rmsMax);

    // ---- harmonics: each drawbar adds energy at exactly its multiple of the melody note ----
    {
        auto bandEnergy = [&](const std::vector<float>& x, float f) {  // Goertzel in 0.1 s chunks
            const int chunk = int(sr * 0.1f);
            double w = 2 * M_PI * f / sr, c = 2 * std::cos(w), e = 0;
            for (size_t c0 = 0; c0 + chunk <= x.size(); c0 += chunk) {
                double s1 = 0, s2 = 0;
                for (int i = 0; i < chunk; i++) { double s0 = x[c0 + i] + c * s1 - s2; s2 = s1; s1 = s0; }
                e += s1 * s1 + s2 * s2 - c * s1 * s2;
            }
            return e;
        };
        auto capture = [&](int bar, float amount) {
            Synth h(sr);
            h.preset = presetIndex("Glass");  // pure sine, so harmonics stand out
            h.space = 1;   // dry
            h.droneOn = false; h.moucheOn = false; h.trompOn = false;
            h.melodyHz[0] = 220.f;
            h.melodyCount = 1;
            if (bar >= 0) h.harmonic[bar] = amount;
            h.touching = true;
            h.crankMode = gurdy::kAuto;
            std::vector<float> x;
            for (int b = 0; b < int(2.0f * sr / block); b++) {
                renderMid(h, buf.data(), block, 0);
                if (b * block > sr) x.insert(x.end(), buf.begin(), buf.end());
            }
            return x;
        };
        auto base = capture(-1, 0);
        const float ratios[] = {0.5f, 2, 3, 4, 5, 6, 7, 8};
        for (int k = 0; k < 8; k++) {
            auto with = capture(k, 1.f);
            double gain = bandEnergy(with, 220.f * ratios[k]) / (bandEnergy(base, 220.f * ratios[k]) + 1e-9);
            CHECK(gain > 10, "harmonic bar %d (x%.1f) only %.1fx energy", k, ratios[k], gain);
        }
        // every bar at full: still finite and limited
        Synth h(sr);
        for (auto& hb : h.harmonic) hb = 1.f;
        h.preset = presetIndex("Electric"); h.touching = true; h.crankMode = gurdy::kAuto;
        float hp = 0;
        for (int b = 0; b < 400; b++) { renderMid(h, buf.data(), block, 0); for (float v : buf) { hp = std::max(hp, std::fabs(v)); if (!std::isfinite(v)) bad = true; } }
        CHECK(hp < 1.f && !bad, "all harmonics: peak %.3f", hp);
        std::printf("harmonics: all 8 drawbars add their harmonic; all-on peak %.2f\n", hp);
    }

    // ---- stereo: Cathedral spreads the sound (left and right differ) ----
    {
        Synth st(sr);
        st.space = 4; st.touching = true; st.crankMode = gurdy::kAuto;
        st.harmonic[2] = 0.8f; st.harmonic[3] = 0.8f;
        double ll = 0, rr = 0, lr = 0;
        for (int b = 0; b < int(3 * sr / block); b++) {
            st.render(gL.data(), gR.data(), block, 0);
            if (b * block > sr) for (int i = 0; i < block; i++) { ll += gL[i] * gL[i]; rr += gR[i] * gR[i]; lr += gL[i] * gR[i]; }
        }
        double corr = lr / std::sqrt(ll * rr);
        std::printf("stereo: L/R correlation %.2f (1.00 would be mono)\n", corr);
        CHECK(corr < 0.97 && corr > 0.3, "stereo correlation %.2f", corr);
    }

    // ---- throat singing climbs the harmonic series as the wheel speeds up ----
    {
        auto peakHarmonic = [&](float crank) {
            Synth th(sr);
            th.preset = presetIndex("Throat");
            th.space = 1; th.droneOn = false; th.moucheOn = false; th.trompOn = false;
            th.melodyHz[0] = 110.f; th.melodyCount = 1; th.touching = true;
            std::vector<float> x;
            int64_t tt = 0;
            for (int b = 0; b < int(2.0f * sr / block); b++) {
                th.fingerSpeed = crank; th.lastMoveNanos = tt;
                renderMid(th, buf.data(), block, tt); tt += blockNs;
                if (b * block > sr) x.insert(x.end(), buf.begin(), buf.end());
            }
            int best = 0; double bestE = 0;
            // short (0.1 s) analysis chunks: the wheel's slight pitch wobble would smear a long one
            const int chunk = int(sr * 0.1f);
            for (int h = 2; h <= 14; h++) {
                double w = 2 * M_PI * 110.0 * h / sr, c = 2 * std::cos(w), e = 0;
                for (size_t c0 = 0; c0 + chunk <= x.size(); c0 += chunk) {
                    double s1 = 0, s2 = 0;
                    for (int i = 0; i < chunk; i++) { double s0 = x[c0 + i] + c * s1 - s2; s2 = s1; s1 = s0; }
                    e += s1 * s1 + s2 * s2 - c * s1 * s2;
                }
                if (e > bestE) { bestE = e; best = h; }
            }
            return best;
        };
        int slow = peakHarmonic(0.5f), fast = peakHarmonic(1.25f);
        std::printf("throat: loudest harmonic %d when cranking slowly, %d when fast\n", slow, fast);
        CHECK(fast > slow + 2, "throat harmonic does not climb (%d -> %d)", slow, fast);
    }

    // ---- looper: record, play back, overdub, undo, stop, clear ----
    {
        gurdy::Band band(sr);
        Synth& lp = band.gurdy[0];
        lp.crankMode = gurdy::kAuto;  // keeps sounding on its own
        lp.space = 1;
        auto runSec = [&](gurdy::Band& s, float sec, double* energy) {
            double e = 0;
            for (int b = 0; b < int(sec * sr / block); b++) {
                s.render(gL.data(), gR.data(), block, 0);
                for (int i = 0; i < block; i++) e += gL[i] * gL[i];
            }
            if (energy) *energy = e / (sec * sr);
        };
        using L = gurdy::Looper;
        runSec(band, 0.5f, nullptr);
        band.loopCommand(L::kTap);  // start recording
        runSec(band, 1.0f, nullptr);
        CHECK(band.loopState == L::kRecording, "not recording");
        band.loopCommand(L::kTap);  // close the loop
        runSec(band, 0.05f, nullptr);
        CHECK(band.loopState == L::kPlaying, "not playing after closing loop");
        CHECK(std::fabs(band.loopSeconds - 1.0f) < 0.02f, "loop length %.3f s", band.loopSeconds.load());
        // silence the live instrument: the loop alone should still sound
        lp.crankMode = gurdy::kHand; lp.touching = false;
        double live0, loopOnly;
        runSec(band, 3.0f, nullptr);  // wheel coasts to a stop
        runSec(band, 1.0f, &loopOnly);
        band.loopCommand(L::kPlayStop);  // stop
        runSec(band, 1.0f, &live0);
        CHECK(band.loopState == L::kStopped, "not stopped");
        CHECK(loopOnly > 0.01 && live0 < 1e-6, "loop playback %.4f, stopped %.6f", loopOnly, live0);
        band.loopCommand(L::kPlayStop);  // play again
        lp.crankMode = gurdy::kAuto;
        band.loopCommand(L::kTap);       // overdub a second layer
        runSec(band, 1.0f, nullptr);
        band.loopCommand(L::kTap);       // back to playing
        lp.crankMode = gurdy::kHand;
        runSec(band, 3.0f, nullptr);
        double twoLayers; runSec(band, 1.0f, &twoLayers);
        CHECK(band.loopLayers == 2, "layers %d", band.loopLayers.load());
        band.loopCommand(L::kUndo);      // remove the overdub
        runSec(band, 1.0f, nullptr);
        double afterUndo; runSec(band, 1.0f, &afterUndo);
        CHECK(band.loopLayers == 1, "layers after undo %d", band.loopLayers.load());
        CHECK(twoLayers > afterUndo * 1.5 && std::fabs(afterUndo - loopOnly) < loopOnly * 0.25,
              "undo: two layers %.4f, after undo %.4f, original %.4f", twoLayers, afterUndo, loopOnly);
        band.loopCommand(L::kClear);
        double cleared; runSec(band, 1.0f, &cleared);
        CHECK(band.loopState == L::kEmpty && cleared < 1e-6, "clear left %.6f", cleared);
        std::printf("looper: 1.00 s loop, playback %.4f, 2 layers %.4f, undo back to %.4f, clear ok\n",
                    loopOnly, twoLayers, afterUndo);
    }

    // ---- many notes at once: every held key sounds, and the total stays in range ----
    {
        Synth pm(sr);
        pm.preset = presetIndex("Glass");
        pm.space = 1; pm.droneOn = false; pm.moucheOn = false; pm.trompOn = false;
        const float notes[8] = {hz(79), hz(76), hz(74), hz(72), hz(71), hz(67), hz(64), hz(60)};
        for (int i = 0; i < 8; i++) pm.melodyHz[i] = notes[i];
        pm.melodyCount = 8;
        pm.touching = true; pm.crankMode = gurdy::kAuto;
        std::vector<float> x;
        float pk = 0;
        for (int b = 0; b < int(2.0f * sr / block); b++) {
            renderMid(pm, buf.data(), block, 0);
            for (float v : buf) { pk = std::max(pk, std::fabs(v)); if (!std::isfinite(v)) bad = true; }
            if (b * block > sr) x.insert(x.end(), buf.begin(), buf.end());
        }
        const int chunk = int(sr * 0.1f);
        auto energyAt = [&](float f) {
            double w = 2 * M_PI * f / sr, c = 2 * std::cos(w), e = 0;
            for (size_t c0 = 0; c0 + chunk <= x.size(); c0 += chunk) {
                double s1 = 0, s2 = 0;
                for (int i = 0; i < chunk; i++) { double s0 = x[c0 + i] + c * s1 - s2; s2 = s1; s1 = s0; }
                e += s1 * s1 + s2 * s2 - c * s1 * s2;
            }
            return e;
        };
        double off = energyAt(hz(61.5f)), weakest = 1e30;  // a quarter tone between notes
        for (float f : notes) weakest = std::min(weakest, energyAt(f));
        std::printf("many notes: 8 held, weakest note %.0fx above the gaps, peak %.2f\n", weakest / (off + 1e-9), pk);
        CHECK(weakest > off * 10, "a held note is missing (%.1fx)", weakest / (off + 1e-9));
        CHECK(pk < 0.95f && !bad, "8 notes peak %.3f", pk);
    }

    // ---- two gurdies: the second joins in duo, sits to the right, and stops when duo ends ----
    {
        gurdy::Band duo(sr);
        for (int g = 0; g < 2; g++) {
            auto& s = duo.gurdy[g];
            s.space = 1; s.droneOn = false; s.moucheOn = false; s.trompOn = false;
            s.crankMode = gurdy::kAuto;
            s.touching = true;
        }
        duo.gurdy[0].crankMode = gurdy::kHand;  // gurdy 0 silent: only gurdy 1 can be heard
        duo.gurdy[0].touching = false;
        duo.gurdy[1].preset = presetIndex("Organ");
        auto measure = [&](float sec, double& l, double& r) {
            l = r = 0;
            for (int b = 0; b < int(sec * sr / block); b++) {
                duo.render(gL.data(), gR.data(), block, 0);
                for (int i = 0; i < block; i++) { l += gL[i] * gL[i]; r += gR[i] * gR[i]; }
            }
        };
        double l0, r0, l1, r1, l2, r2;
        measure(1.0f, l0, r0);                 // duo off: gurdy 1 not heard
        duo.duo = true;
        measure(0.5f, l1, r1);
        measure(1.0f, l1, r1);                 // duo on
        duo.duo = false;
        duo.gurdy[1].crankMode = gurdy::kHand; duo.gurdy[1].touching = false;
        measure(4.0f, l2, r2);
        measure(0.5f, l2, r2);                 // after the tail
        std::printf("duo: second gurdy off %.4f, on %.2f (right/left %.1f), after %.5f\n",
                    l0 + r0, l1 + r1, r1 / (l1 + 1e-9), l2 + r2);
        CHECK(l0 + r0 < 1e-6, "gurdy 1 heard without duo");
        CHECK(l1 + r1 > 100, "gurdy 1 silent in duo");
        CHECK(r1 > l1 * 1.5, "gurdy 1 not placed to the right");
        CHECK(l2 + r2 < 1e-4, "gurdy 1 still sounding after duo");
    }

    if (argc > 2) {  // a tour of every voice: crank up, a tune with chords, a few coups, let go
        std::vector<float> tour;
        const int tune[] = {67, 71, 74, 72, 71, 69, 71, 67, 69, 71, 72, 74};
        for (int pi = 0; pi < gurdy::kPresetCount; pi++) {
            Synth v(sr);
            v.preset = pi;
            int64_t tt = 0;
            int blocks = int(5.0f * sr / block);
            for (int b = 0; b < blocks; b++) {
                float sec = b * block / sr;
                v.touching = sec < 4.0f;
                bool coup = sec > 2.8f && sec < 3.8f && std::fmod(sec, 0.25f) < 0.09f;
                v.fingerSpeed = coup ? 2.3f : 1.1f;
                v.lastMoveNanos = tt;
                int m = tune[int(sec * 3.2f) % 12];
                v.melodyHz[0] = hz(m); v.melodyHz[1] = hz(m - (m % 12 == 2 || m % 12 == 9 || m % 12 == 4 ? 3 : 4));
                v.melodyCount = sec > 1.6f ? 2 : 1;
                v.render(gL.data(), gR.data(), block, tt);
                tt += blockNs;
                for (int i = 0; i < block; i++) { tour.push_back(gL[i]); tour.push_back(gR[i]); }
            }
            tour.insert(tour.end(), int(sr * 0.4f) * 2, 0.f);
        }
        // finale: a loop built in layers. Gurdy drone and tune, then Glass with bell harmonics
        // in a cathedral on top, then Throat climbing its overtones over both.
        {
            gurdy::Band band(sr);
            Synth& v = band.gurdy[0];
            v.space = 4;
            int64_t tt = 0;
            const float loopLen = 3.75f;  // 12 notes at 3.2 per second
            auto play = [&](float seconds, bool touch, int presetIdx, float startSec) {
                v.preset = presetIdx;
                for (int b = 0; b < int(seconds * sr / block); b++) {
                    float sec = startSec + b * block / sr;
                    v.touching = touch;
                    v.fingerSpeed = presetIdx == presetIndex("Throat") ? 0.6f + 0.25f * std::fmod(sec, loopLen) : 1.1f;
                    v.lastMoveNanos = tt;
                    int m = tune[int(std::max(0.f, sec) * 3.2f) % 12] + (presetIdx == presetIndex("Glass") ? 12 : 0);
                    if (presetIdx == presetIndex("Throat")) m = 55;
                    v.melodyHz[0] = hz(m);
                    v.melodyCount = 1;
                    band.render(gL.data(), gR.data(), block, tt);
                    tt += blockNs;
                    for (int i = 0; i < block; i++) { tour.push_back(gL[i]); tour.push_back(gR[i]); }
                }
            };
            using L = gurdy::Looper;
            play(0.6f, true, 0, -0.6f);
            band.loopCommand(L::kTap);
            play(loopLen, true, 0, 0);
            band.loopCommand(L::kTap);  // loop closes; Glass with bell harmonics overdubs
            const float bell[8] = {0, 0.3f, 0.7f, 0, 0.6f, 0, 0.5f, 0};
            for (int k = 0; k < 8; k++) v.harmonic[k] = bell[k];
            band.loopCommand(L::kTap);
            play(loopLen, true, presetIndex("Glass"), 0);
            band.loopCommand(L::kTap);
            for (auto& hb : v.harmonic) hb = 0.f;
            play(loopLen, true, presetIndex("Throat"), 0);  // live on top of the loop
            play(loopLen, false, 0, 0);                    // just the loop
            band.loopCommand(L::kPlayStop);
            play(2.0f, false, 0, 0);                       // reverb tail
        }
        FILE* f = std::fopen(argv[2], "wb");
        int n = int(tour.size()), bytes = n * 2, rate = int(sr), br = rate * 4, v32;
        short v16;
        std::fwrite("RIFF", 1, 4, f); v32 = 36 + bytes; std::fwrite(&v32, 4, 1, f);
        std::fwrite("WAVEfmt ", 1, 8, f); v32 = 16; std::fwrite(&v32, 4, 1, f);
        v16 = 1; std::fwrite(&v16, 2, 1, f); v16 = 2; std::fwrite(&v16, 2, 1, f);  // PCM, stereo
        std::fwrite(&rate, 4, 1, f); std::fwrite(&br, 4, 1, f);
        v16 = 4; std::fwrite(&v16, 2, 1, f); v16 = 16; std::fwrite(&v16, 2, 1, f);
        std::fwrite("data", 1, 4, f); std::fwrite(&bytes, 4, 1, f);
        for (float x : tour) { short s16 = short(std::max(-1.f, std::min(1.f, x)) * 32767); std::fwrite(&s16, 2, 1, f); }
        std::fclose(f);
        std::printf("wrote voice tour (%.1f s, stereo) to %s\n", n / 2 / sr, argv[2]);
    }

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
