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
#pragma once

#include <atomic>
#include <cmath>
#include <cstdint>

namespace gurdy {

enum CrankMode { kHand = 0, kFlywheel = 1, kAuto = 2 };

struct Biquad {  // RBJ band-pass, constant 0 dB peak gain
    float b0 = 0, b2 = 0, a1 = 0, a2 = 0, x1 = 0, x2 = 0, y1 = 0, y2 = 0;
    void bandpass(float sr, double f, double q) {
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

class Synth {
public:
    static constexpr int kMaxVoices = 3;

    // ---- controls (written from the UI thread) ----
    std::atomic<float> melodyHz[kMaxVoices];
    std::atomic<int> melodyCount{1};
    std::atomic<float> droneHz{98.f}, moucheHz{196.f}, trompHz{293.66f};
    std::atomic<bool> droneOn{true}, moucheOn{true}, trompOn{true}, glide{false};
    std::atomic<int> crankMode{kHand};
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
        body1_.bandpass(sr_, 290, 2.0);
        body2_.bandpass(sr_, 1050, 2.5);
        body3_.bandpass(sr_, 2900, 2.2);
    }

    float sampleRate() const { return sr_; }

    void render(float* out, int n, int64_t nowNanos) {
        updateWheel(n / sr_, nowNanos);

        float mel[kMaxVoices];
        const int count = melodyCount.load(std::memory_order_acquire);
        for (int v = 0; v < kMaxVoices; v++) mel[v] = melodyHz[v].load(std::memory_order_relaxed);

        const float glideCoef = coef(glide.load() ? 0.07f : 0.006f);
        const float smooth = coef(0.012f), gateSmooth = coef(0.02f);
        const float buzzAtk = coef(0.004f), buzzRel = coef(0.035f);
        const float dOn = droneOn.load() ? 1.f : 0.f, muOn = moucheOn.load() ? 1.f : 0.f,
                    tOn = trompOn.load() ? 1.f : 0.f;
        const float dHz = droneHz.load(), muHz = moucheHz.load(), tHz = trompHz.load();
        const float buzzRate = 34.f + 20.f * std::min(speed_, 2.5f);
        const double up = 1.0016, down = 0.9984;  // about +-2.8 cents between paired strings

        float bzMax = 0.f;
        for (int i = 0; i < n; i++) {
            lvl_ += (lvlTarget_ - lvl_) * smooth;
            jit_ += (jitTarget_ - jit_) * 0.0005f;
            const float pm = 1.f + jit_;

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
                const double f = mHz_[v] * pm / sr_, d1 = f * up, d2 = f * down;
                mPh1_[v] = wrap(mPh1_[v] + d1);
                mPh2_[v] = wrap(mPh2_[v] + d2);
                melody += mGain_[v] * 0.5f * (saw(mPh1_[v], d1) + saw(mPh2_[v], d2));
            }

            // ---- drones ----
            dGain_ += (dOn - dGain_) * gateSmooth;
            muGain_ += (muOn - muGain_) * gateSmooth;
            tGain_ += (tOn - tGain_) * gateSmooth;
            float drone = 0.f, mouche = 0.f, tromp = 0.f;
            if (dGain_ > 1e-4f) {
                const double f = dHz * pm / sr_;
                dPh1_ = wrap(dPh1_ + f * up);
                dPh2_ = wrap(dPh2_ + f * down);
                drone = dGain_ * 0.5f * (saw(dPh1_, f) + saw(dPh2_, f));
            }
            if (muGain_ > 1e-4f) {
                const double f = muHz * pm / sr_;
                muPh1_ = wrap(muPh1_ + f * up);
                muPh2_ = wrap(muPh2_ + f * down);
                mouche = muGain_ * 0.5f * (saw(muPh1_, f) + saw(muPh2_, f));
            }

            // ---- trompette + chien ----
            buzzEnv_ += (buzzTarget_ - buzzEnv_) * (buzzTarget_ > buzzEnv_ ? buzzAtk : buzzRel);
            if (buzzEnv_ > bzMax) bzMax = buzzEnv_;
            if (tGain_ > 1e-4f) {
                const double f = tHz * pm / sr_;
                tPh1_ = wrap(tPh1_ + f);
                tPh2_ = wrap(tPh2_ + f * 1.003);
                const float s = saw(tPh1_, f);
                const float plain = s * 0.45f;
                float o = plain;
                if (buzzEnv_ > 1e-3f) {
                    buzzPh_ = wrap(buzzPh_ + buzzRate / sr_);
                    const float am = buzzPh_ < 0.42 ? 1.f : 0.18f;
                    amSm_ += (am - amSm_) * 0.08f;
                    // the dog slaps the soundboard: a nasal narrow pulse + rattle noise
                    const float pulse = (s > 0.45f ? 1.f : -0.28f) + 0.5f * saw(tPh2_, f);
                    const float buzzSig = amSm_ * (pulse * 0.75f + noise() * 0.45f);
                    o = plain * (1.f - 0.4f * buzzEnv_) + buzzSig * buzzEnv_ * 1.1f;
                }
                tromp = tGain_ * o;
            }

            // ---- bow / rosin noise ----
            const float nz = noise();
            nlp_ += (nz - nlp_) * 0.35f;
            nbp_ += ((nz - nlp_) - nbp_) * 0.5f;

            float x = (melody * 0.55f + drone * 0.40f + mouche * 0.28f + tromp * 0.42f + nbp_ * 0.05f) * lvl_;

            lp1_ += (x - lp1_) * lpCoef_;  // brightness
            lp2_ += (lp1_ - lp2_) * lpCoef_;
            x = lp2_;

            // wooden body resonances
            const float y = 0.65f * x + 0.9f * body1_.process(x) + 0.55f * body2_.process(x) +
                            0.35f * body3_.process(x);
            const float dc = y - dcX_ + 0.995f * dcY_;  // DC blocker
            dcX_ = y;
            dcY_ = dc;
            out[i] = std::tanh(dc * 1.15f) * 0.88f;
        }
        level.store(lvl_, std::memory_order_relaxed);
        buzz.store(bzMax, std::memory_order_relaxed);
    }

private:
    float sr_ = 48000.f;
    float speed_ = 0.f;
    double angle_ = 0.0;
    float lvl_ = 0.f, lvlTarget_ = 0.f;
    double mPh1_[kMaxVoices] = {}, mPh2_[kMaxVoices] = {};
    float mHz_[kMaxVoices] = {}, mGain_[kMaxVoices] = {};
    double dPh1_ = 0, dPh2_ = 0.37, muPh1_ = 0.1, muPh2_ = 0.6, tPh1_ = 0.2, tPh2_ = 0.7, buzzPh_ = 0;
    float dGain_ = 0, muGain_ = 0, tGain_ = 0, buzzEnv_ = 0, buzzTarget_ = 0, amSm_ = 0;
    float lp1_ = 0, lp2_ = 0, lpCoef_ = 0.3f, nlp_ = 0, nbp_ = 0, dcX_ = 0, dcY_ = 0;
    uint32_t rng_ = 0x1234567u;
    float jit_ = 0, jitTarget_ = 0;
    Biquad body1_, body2_, body3_;

    inline float coef(float tau) const { return 1.f - std::exp(-1.f / (tau * sr_)); }
    static inline double wrap(double p) { return p >= 1.0 ? p - 1.0 : p; }
    static inline float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

    inline float noise() {
        rng_ ^= rng_ << 13;
        rng_ ^= rng_ >> 17;
        rng_ ^= rng_ << 5;
        return (rng_ & 0xffffff) / 8388608.f - 1.f;
    }

    // band-limited sawtooth (polyBLEP); ph in [0,1)
    static inline float saw(double ph, double dt) {
        double v = 2 * ph - 1;
        if (ph < dt) {
            double t = ph / dt;
            v -= t + t - t * t - 1;
        } else if (ph > 1 - dt) {
            double t = (ph - 1) / dt;
            v -= t * t + t + t + 1;
        }
        return float(v);
    }

    void updateWheel(float dt, int64_t now) {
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
        buzzTarget_ = (trompOn.load() && speed_ > thr) ? clampf(0.45f + (speed_ - thr) / 0.3f, 0.f, 1.f) : 0.f;
        const float cutoff = 900.f + 4200.f * std::min(lvlTarget_, 1.1f);
        lpCoef_ = 1.f - std::exp(-2.f * float(M_PI) * cutoff / sr_);
        jitTarget_ = noise() * 0.0012f * std::min(1.f, speed_);  // an imperfect wheel

        wheelSpeed.store(speed_, std::memory_order_relaxed);
        wheelAngle.store(float(angle_), std::memory_order_relaxed);
    }
};

}  // namespace gurdy
