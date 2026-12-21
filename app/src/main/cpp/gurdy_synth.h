// Hurdy-gurdy sound engine. Header-only, no Android dependencies, so it can be
// unit-tested on a desktop with plain g++ (see app/src/test/cpp/synth_test.cpp).
//
// Model: every string is "bowed" by the wheel, so all strings get louder and brighter
// with wheel speed. Strings:
//  - melody (chanterelles): up to 3 voices (melody + parallel harmony), two detuned strings each
//  - bourdon: low drone two octaves below the open melody note
//  - mouche: drone one octave below
//  - trompette: drone a fourth below, with the "chien" (dog) buzzing bridge that rattles when
//    the wheel spins faster than a threshold (the "coup" technique)
// The tone of all of this comes from the selected voice (gurdy_presets.h).
#pragma once

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <vector>

#include "gurdy_presets.h"

namespace gurdy {

enum CrankMode { kHand = 0, kFlywheel = 1, kAuto = 2 };

struct Biquad {  // RBJ band-pass, constant 0 dB peak gain
    float b0 = 0, b2 = 0, a1 = 0, a2 = 0, x1 = 0, x2 = 0, y1 = 0, y2 = 0;
    void bandpass(float sr, double f, double q) {
        f = std::min(f, sr * 0.45);
        double w = 2 * M_PI * f / sr, alpha = std::sin(w) / (2 * q), a0 = 1 + alpha;
        b0 = float(alpha / a0); b2 = float(-alpha / a0);
        a1 = float(-2 * std::cos(w) / a0); a2 = float((1 - alpha) / a0);
        x1 = x2 = y1 = y2 = 0;
    }
    inline float process(float x) {
        float y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2;
        x2 = x1; x1 = x; y2 = y1; y1 = y;
        return y;
    }
};

// Resonant low-pass (topology-preserving state-variable filter).
struct Svf {
    float a1 = 1, a2 = 0, a3 = 0, ic1 = 0, ic2 = 0;
    void set(float sr, float fc, float q) {
        fc = std::min(fc, sr * 0.45f);
        float g = std::tan(float(M_PI) * fc / sr), k = 1.f / q;
        a1 = 1.f / (1.f + g * (g + k));
        a2 = g * a1;
        a3 = g * a2;
    }
    inline float process(float x) {
        float v3 = x - ic2, v1 = a1 * ic1 + a2 * v3, v2 = ic2 + a2 * ic1 + a3 * v3;
        ic1 = 2 * v1 - ic1;
        ic2 = 2 * v2 - ic2;
        return v2;
    }
    void reset() { ic1 = ic2 = 0; }
};

// One string: a phase-accumulating oscillator in the shape the voice asks for.
struct Osc {
    double ph[3] = {0.0, 0.31, 0.67};

    static inline double wrap(double p) { return p >= 1.0 ? p - 1.0 : p; }

    // band-limited sawtooth (polyBLEP); ph in [0,1)
    static inline float saw(double p, double dt) {
        double v = 2 * p - 1;
        if (p < dt) {
            double t = p / dt;
            v -= t + t - t * t - 1;
        } else if (p > 1 - dt) {
            double t = (p - 1) / dt;
            v -= t * t + t + t + 1;
        }
        return float(v);
    }

    inline float next(const Preset& p, double dt) {
        ph[0] = wrap(ph[0] + dt);
        switch (p.wave) {
            case kPulse: {
                double w = p.pulseWidth;
                return 0.5f * (saw(ph[0], dt) - saw(wrap(ph[0] + w), dt)) * 2.f + float(2 * w - 1);
            }
            case kOrgan: {
                float s = std::sin(float(2 * M_PI) * float(ph[0])), c = std::cos(float(2 * M_PI) * float(ph[0]));
                float h2 = 2 * s * c, h3 = s * (3 - 4 * s * s), h4 = 2 * h2 * (1 - 2 * s * s);
                return 0.8f * s + 0.55f * h2 + 0.35f * h3 + 0.25f * h4;  // drawbar-ish
            }
            case kSuperSaw: {
                const double spread = 0.0075;
                ph[1] = wrap(ph[1] + dt * (1 - spread));
                ph[2] = wrap(ph[2] + dt * (1 + spread));
                return 0.5f * (saw(ph[0], dt) + saw(ph[1], dt) + saw(ph[2], dt));
            }
            default:
                return saw(ph[0], dt);
        }
    }
};

// Feedback comb tuned to a pitch: a set of strings that ring along with what is played.
struct SympatheticString {
    std::vector<float> buf;
    int w = 0;
    float delay = 100, lp = 0;
    void init(int maxLen) { buf.assign(maxLen, 0.f); w = 0; lp = 0; }
    void tune(float sr, float hz) { delay = std::min(float(buf.size() - 2), sr / hz); }
    inline float process(float x, float fb) {
        const int n = int(buf.size());
        float rp = float(w) - delay;
        if (rp < 0) rp += n;
        int i0 = int(rp);
        float fr = rp - i0, y = buf[i0] + (buf[(i0 + 1) % n] - buf[i0]) * fr;
        lp += (y - lp) * 0.45f;  // string damping
        buf[w] = x + lp * fb;
        if (++w >= n) w = 0;
        return y;
    }
};

// Small mono reverb (four combs, two all-passes, in the Freeverb style).
struct Reverb {
    std::vector<float> comb[4], ap[2];
    int ci[4] = {}, ai[2] = {};
    float filt[4] = {};
    void init(float sr) {
        const int combLen[4] = {1116, 1188, 1277, 1356}, apLen[2] = {556, 441};
        for (int i = 0; i < 4; i++) { comb[i].assign(int(combLen[i] * sr / 44100.f), 0.f); ci[i] = 0; filt[i] = 0; }
        for (int i = 0; i < 2; i++) { ap[i].assign(int(apLen[i] * sr / 44100.f), 0.f); ai[i] = 0; }
    }
    inline float process(float x, float size) {
        float in = x * 0.03f, out = 0;
        for (int i = 0; i < 4; i++) {
            float y = comb[i][ci[i]];
            filt[i] = y * 0.6f + filt[i] * 0.4f;
            comb[i][ci[i]] = in + filt[i] * size;
            if (++ci[i] >= int(comb[i].size())) ci[i] = 0;
            out += y;
        }
        for (int i = 0; i < 2; i++) {
            float b = ap[i][ai[i]];
            ap[i][ai[i]] = out + b * 0.5f;
            out = b - out;
            if (++ai[i] >= int(ap[i].size())) ai[i] = 0;
        }
        return out;
    }
};

class Synth {
public:
    static constexpr int kMaxVoices = 3;

    // ---- controls (written from the UI thread) ----
    std::atomic<float> melodyHz[kMaxVoices];
    std::atomic<int> melodyCount{1};
    std::atomic<float> droneHz{98.f}, moucheHz{196.f}, trompHz{293.66f};
    std::atomic<bool> droneOn{true}, moucheOn{true}, trompOn{true}, glide{false};
    std::atomic<int> crankMode{kHand};
    std::atomic<int> preset{0};
    std::atomic<float> buzzThreshold{1.45f};  // wheel revolutions per second
    std::atomic<bool> touching{false};        // finger on the crank
    std::atomic<float> fingerSpeed{0.f};      // rev/s
    std::atomic<int64_t> lastMoveNanos{0}, coupUntilNanos{0};

    // ---- state the UI reads ----
    std::atomic<float> wheelSpeed{0.f}, wheelAngle{0.f}, level{0.f}, buzz{0.f};

    explicit Synth(float sampleRate) {
        for (auto& m : melodyHz) m.store(392.f);
        setSampleRate(sampleRate);
    }

    // Call only while not rendering.
    void setSampleRate(float sampleRate) {
        sr_ = sampleRate;
        reverb_.init(sr_);
        delay_.assign(int(sr_ * 1.0f) + 2, 0.f);
        delayW_ = 0;
        const int symLen = int(sr_ / 40.f) + 4;
        for (auto& s : sym_) s.init(symLen);
        loadPreset(preset.load());
    }

    float sampleRate() const { return sr_; }

    void render(float* out, int n, int64_t nowNanos) {
        const int want = preset.load(std::memory_order_relaxed);
        if (want != loaded_) loadPreset(want);
        const Preset& P = kPresets[loaded_];

        updateWheel(n / sr_, nowNanos, P);

        float mel[kMaxVoices];
        const int count = melodyCount.load(std::memory_order_acquire);
        for (int v = 0; v < kMaxVoices; v++) mel[v] = melodyHz[v].load(std::memory_order_relaxed);

        // key click when the melody note changes (a tangent hitting the string)
        if (std::fabs(mel[0] - lastMel_) > 0.5f) {
            if (lastMel_ > 0) clickEnv_ = 1.f;
            lastMel_ = mel[0];
        }

        const float glideCoef = coef(glide.load() ? 0.07f : 0.006f);
        const float lvlAtk = coef(P.attack), lvlRel = coef(P.release), gateSmooth = coef(0.02f);
        const float buzzAtk = coef(0.004f), buzzRel = coef(0.035f), clickDecay = std::exp(-1.f / (0.006f * sr_));
        const float dOn = droneOn.load() ? 1.f : 0.f, muOn = moucheOn.load() ? 1.f : 0.f,
                    tOn = trompOn.load() ? 1.f : 0.f;
        const float dHz = droneHz.load(), muHz = moucheHz.load(), tHz = trompHz.load();
        const float buzzRate = 34.f + 20.f * std::min(speed_, 2.5f);
        const double up = std::pow(2.0, P.detuneCents / 2400.0), down = 1.0 / up;
        const float vibInc = P.vibRate / sr_;

        // sympathetic strings ring at the key's root and fifth
        if (P.sympathetic > 0) {
            sym_[0].tune(sr_, muHz * 2);
            sym_[1].tune(sr_, muHz * 3);
        }

        float bzMax = 0.f;
        for (int i = 0; i < n; i++) {
            lvl_ += (lvlTarget_ - lvl_) * (lvlTarget_ > lvl_ ? lvlAtk : lvlRel);
            jit_ += (jitTarget_ - jit_) * 0.0005f;
            float pm = 1.f + jit_;
            if (P.vibDepth > 0) {
                vibPh_ += vibInc;
                if (vibPh_ >= 1) vibPh_ -= 1;
                pm *= 1.f + P.vibDepth * std::sin(float(2 * M_PI) * vibPh_);
            }

            // ---- melody voices ----
            float melody = 0.f;
            for (int v = 0; v < kMaxVoices; v++) {
                const bool active = v < count;
                if (active) {
                    if (mHz_[v] <= 0.f) mHz_[v] = mel[v];
                    else mHz_[v] += (mel[v] - mHz_[v]) * glideCoef;
                }
                const float gT = active ? (v == 0 ? 1.f : 0.6f) : 0.f;
                mGain_[v] += (gT - mGain_[v]) * gateSmooth;
                if (mGain_[v] < 1e-4f && !active) continue;
                const double f = mHz_[v] * pm / sr_;
                melody += mGain_[v] * 0.5f * (mel1_[v].next(P, f * up) + mel2_[v].next(P, f * down));
            }

            // ---- drones ----
            dGain_ += (dOn - dGain_) * gateSmooth;
            muGain_ += (muOn - muGain_) * gateSmooth;
            tGain_ += (tOn - tGain_) * gateSmooth;
            float drone = 0.f, mouche = 0.f, tromp = 0.f;
            if (dGain_ > 1e-4f) {
                const double f = dHz * pm / sr_;
                drone = dGain_ * 0.5f * (dr1_.next(P, f * up) + dr2_.next(P, f * down));
            }
            if (muGain_ > 1e-4f) {
                const double f = muHz * pm / sr_;
                mouche = muGain_ * 0.5f * (mu1_.next(P, f * up) + mu2_.next(P, f * down));
            }

            // ---- trompette + chien ----
            buzzEnv_ += (buzzTarget_ - buzzEnv_) * (buzzTarget_ > buzzEnv_ ? buzzAtk : buzzRel);
            if (buzzEnv_ > bzMax) bzMax = buzzEnv_;
            if (tGain_ > 1e-4f) {
                const double f = tHz * pm / sr_;
                const float s = tr1_.next(P, f);
                const float plain = s * 0.45f;
                float o = plain;
                if (buzzEnv_ > 1e-3f) {
                    buzzPh_ = Osc::wrap(buzzPh_ + buzzRate / sr_);
                    const float am = buzzPh_ < 0.42 ? 1.f : 0.18f;
                    amSm_ += (am - amSm_) * 0.08f;
                    // the dog slaps the soundboard: a nasal narrow pulse + rattle noise
                    const float s2 = tr2_.next(P, f * 1.003);
                    const float pulse = (s > 0.45f ? 1.f : -0.28f) + 0.5f * s2;
                    const float buzzSig = amSm_ * (pulse * 0.75f + noise() * P.rattle);
                    o = plain * (1.f - 0.4f * buzzEnv_) + buzzSig * buzzEnv_ * 1.1f;
                }
                tromp = tGain_ * o;
            }

            // ---- bow / rosin noise ----
            const float nz = noise();
            nlp_ += (nz - nlp_) * 0.35f;
            nbp_ += ((nz - nlp_) - nbp_) * 0.5f;

            float x = (melody * P.melGain + drone * P.droneGain + mouche * P.moucheGain + tromp * P.trompGain +
                       nbp_ * P.bowNoise) * lvl_;

            // key click, heard even without cranking
            if (clickEnv_ > 1e-3f) {
                x += nbp_ * clickEnv_ * P.click * 1.6f;
                clickEnv_ *= clickDecay;
            }

            x = filter_.process(x);  // brightness follows the wheel

            // body / cabinet / vowel resonances
            float y = P.bodyDry * x + P.bodyG[0] * body_[0].process(x) + P.bodyG[1] * body_[1].process(x) +
                      P.bodyG[2] * body_[2].process(x);

            if (P.sympathetic > 0)
                y += P.sympathetic * 0.5f * (sym_[0].process(y * 0.3f, 0.965f) + sym_[1].process(y * 0.3f, 0.955f));

            y = std::tanh(y * P.drive);  // saturation (heavy for Electric)
            if (P.cabinet > 0) {
                cab1_ += (y - cab1_) * cabCoef_;
                cab2_ += (cab1_ - cab2_) * cabCoef_;
                y = cab2_ * 1.25f;
            }

            if (P.delayMix > 0) {  // echo
                const int dn = int(delay_.size());
                int rp = delayW_ - int(P.delayTime * sr_);
                if (rp < 0) rp += dn;
                const float d = delay_[rp];
                delay_[delayW_] = y + d * P.delayFeedback;
                if (++delayW_ >= dn) delayW_ = 0;
                y += d * P.delayMix;
            }
            if (P.reverbMix > 0) y += reverb_.process(y, P.reverbSize) * P.reverbMix * 4.f;

            const float dc = y - dcX_ + 0.995f * dcY_;  // DC blocker
            dcX_ = y;
            dcY_ = dc;
            out[i] = std::tanh(dc * P.outGain * 1.1f) * 0.9f;
        }
        level.store(lvl_, std::memory_order_relaxed);
        buzz.store(P.buzz > 0 ? bzMax : 0.f, std::memory_order_relaxed);
    }

private:
    float sr_ = 48000.f;
    int loaded_ = -1;
    float speed_ = 0.f;
    double angle_ = 0.0;
    float lvl_ = 0.f, lvlTarget_ = 0.f;
    Osc mel1_[kMaxVoices], mel2_[kMaxVoices], dr1_, dr2_, mu1_, mu2_, tr1_, tr2_;
    float mHz_[kMaxVoices] = {}, mGain_[kMaxVoices] = {};
    double buzzPh_ = 0;
    float dGain_ = 0, muGain_ = 0, tGain_ = 0, buzzEnv_ = 0, buzzTarget_ = 0, amSm_ = 0;
    float nlp_ = 0, nbp_ = 0, dcX_ = 0, dcY_ = 0;
    float clickEnv_ = 0, lastMel_ = 0, vibPh_ = 0;
    float cab1_ = 0, cab2_ = 0, cabCoef_ = 1;
    uint32_t rng_ = 0x1234567u;
    float jit_ = 0, jitTarget_ = 0;
    Svf filter_;
    Biquad body_[3];
    SympatheticString sym_[2];
    Reverb reverb_;
    std::vector<float> delay_;
    int delayW_ = 0;

    void loadPreset(int idx) {
        if (idx < 0 || idx >= kPresetCount) idx = 0;
        loaded_ = idx;
        const Preset& P = kPresets[idx];
        for (int b = 0; b < 3; b++) body_[b].bandpass(sr_, P.bodyF[b], P.bodyQ[b]);
        filter_.reset();
        cabCoef_ = P.cabinet > 0 ? 1.f - std::exp(-2.f * float(M_PI) * P.cabinet / sr_) : 1.f;
    }

    inline float coef(float tau) const { return 1.f - std::exp(-1.f / (tau * sr_)); }
    static inline float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

    inline float noise() {
        rng_ ^= rng_ << 13;
        rng_ ^= rng_ >> 17;
        rng_ ^= rng_ << 5;
        return (rng_ & 0xffffff) / 8388608.f - 1.f;
    }

    void updateWheel(float dt, int64_t now, const Preset& P) {
        const int mode = crankMode.load();
        const float thr = buzzThreshold.load();
        float target, tau;
        if (mode == kAuto) {  // wheel spins itself; taps give "coups" (speed bursts)
            const bool coup = now < coupUntilNanos.load();
            target = coup ? std::max(thr * 1.3f, 1.6f) : 1.0f;
            tau = coup ? 0.03f : 0.12f;
        } else if (touching.load()) {
            // a finger resting still on the crank brakes the wheel
            const bool still = now - lastMoveNanos.load() > 80000000LL;
            target = still ? 0.f : fingerSpeed.load();
            tau = target > speed_ ? 0.035f : (mode == kFlywheel && !still ? 0.5f : 0.09f);
        } else {
            target = 0.f;
            tau = mode == kFlywheel ? 7.0f : 0.9f;  // coasting on the wheel's inertia
        }
        speed_ += (target - speed_) * (1.f - std::exp(-dt / tau));
        if (speed_ < 0.01f && target == 0.f) speed_ = 0.f;
        angle_ += speed_ * dt * 2 * M_PI;
        if (angle_ > 2 * M_PI) angle_ -= 2 * M_PI;

        lvlTarget_ = clampf((speed_ - 0.12f) / 0.88f, 0.f, 1.25f);
        buzzTarget_ = (P.buzz > 0 && trompOn.load() && speed_ > thr)
                          ? clampf((0.45f + (speed_ - thr) / 0.3f) * P.buzz, 0.f, 1.f) : 0.f;
        filter_.set(sr_, P.cutoffBase + P.cutoffRange * std::min(lvlTarget_, 1.1f), P.resonance);
        jitTarget_ = noise() * 0.0012f * std::min(1.f, speed_);  // an imperfect wheel

        wheelSpeed.store(speed_, std::memory_order_relaxed);
        wheelAngle.store(float(angle_), std::memory_order_relaxed);
    }
};

}  // namespace gurdy
