// Low-latency audio output with Oboe (AAudio on Android 8.1+, OpenSL ES below),
// plus the JNI bridge used by NativeInstrument.java.
#include <jni.h>
#include <oboe/Oboe.h>
#include <time.h>

#include <algorithm>
#include <memory>
#include <mutex>
#include <vector>

#include "gurdy_synth.h"

namespace {

int64_t nowNanos() {
    timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);  // same clock as Java's System.nanoTime()
    return int64_t(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
}

class Engine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    gurdy::Band band{48000.f};

    bool start() {
        std::lock_guard<std::mutex> lock(mutex_);
        wantRunning_ = true;
        return openLocked();
    }

    void stop() {
        std::lock_guard<std::mutex> lock(mutex_);
        wantRunning_ = false;
        closeLocked();
    }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* data, int32_t frames) override {
        if (tuner_) tuner_->tune();  // shrinks the buffer to the lowest glitch-free size
        auto* out = static_cast<float*>(data);
        const int ch = stream->getChannelCount();
        const int64_t now = nowNanos();
        for (int done = 0; done < frames;) {  // in chunks that fit the preallocated buffers
            const int n = std::min(frames - done, kChunk);
            band.render(left_.data(), right_.data(), n, now);
            float* o = out + done * ch;
            for (int i = 0; i < n; i++) {
                if (ch == 1) {
                    o[i] = 0.5f * (left_[i] + right_[i]);
                } else {
                    o[i * ch] = left_[i];
                    o[i * ch + 1] = right_[i];
                    for (int c = 2; c < ch; c++) o[i * ch + c] = 0.f;
                }
            }
            done += n;
        }
        return oboe::DataCallbackResult::Continue;
    }

    void onErrorAfterClose(oboe::AudioStream*, oboe::Result error) override {
        // e.g. headphones plugged in: the stream is gone, open a new one
        if (error == oboe::Result::ErrorDisconnected) {
            std::lock_guard<std::mutex> lock(mutex_);
            stream_.reset();
            tuner_.reset();
            if (wantRunning_) openLocked();
        }
    }

private:
    std::mutex mutex_;
    std::shared_ptr<oboe::AudioStream> stream_;
    std::unique_ptr<oboe::LatencyTuner> tuner_;
    static constexpr int kChunk = 1024;
    std::vector<float> left_ = std::vector<float>(kChunk), right_ = std::vector<float>(kChunk);
    bool wantRunning_ = false;

    bool openLocked() {
        if (stream_) return true;
        oboe::AudioStreamBuilder b;
        b.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Exclusive)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Stereo)
            ->setUsage(oboe::Usage::Game)
            ->setContentType(oboe::ContentType::Music)
            ->setDataCallback(this)
            ->setErrorCallback(this);
        if (b.openStream(stream_) != oboe::Result::OK) {
            stream_.reset();
            return false;
        }
        band.setSampleRate(float(stream_->getSampleRate()));
        tuner_ = std::make_unique<oboe::LatencyTuner>(*stream_);
        if (stream_->requestStart() != oboe::Result::OK) {
            closeLocked();
            return false;
        }
        return true;
    }

    void closeLocked() {
        if (stream_) {
            stream_->stop();
            stream_->close();
            stream_.reset();
        }
        tuner_.reset();
    }
};

Engine* engine() {
    static Engine* e = new Engine();  // lives for the whole process
    return e;
}

}  // namespace

#define JNI(ret, name) extern "C" JNIEXPORT ret JNICALL Java_app_easygurdy_NativeInstrument_##name

JNI(jboolean, nStart)(JNIEnv*, jclass) { return engine()->start(); }
JNI(void, nStop)(JNIEnv*, jclass) { engine()->stop(); }

// Gurdy 0 or 1 (the second gurdy, heard in duo mode).
gurdy::Synth& gurdyAt(jint g) { return engine()->band.gurdy[g == 1 ? 1 : 0]; }

JNI(void, nSetMelody)(JNIEnv* env, jclass, jint g, jfloatArray hz) {
    auto& s = gurdyAt(g);
    const jsize n = std::min<jsize>(env->GetArrayLength(hz), gurdy::Synth::kMaxVoices);
    if (n <= 0) return;
    jfloat buf[gurdy::Synth::kMaxVoices];
    env->GetFloatArrayRegion(hz, 0, n, buf);
    for (int i = 0; i < n; i++) s.melodyHz[i].store(buf[i], std::memory_order_relaxed);
    s.melodyCount.store(n, std::memory_order_release);
}

JNI(void, nSetDrones)(JNIEnv*, jclass, jfloat drone, jfloat mouche, jfloat tromp) {
    for (auto& s : engine()->band.gurdy) {
        s.droneHz = drone;
        s.moucheHz = mouche;
        s.trompHz = tromp;
    }
}

JNI(void, nSetOptions)(JNIEnv*, jclass, jint g, jboolean droneOn, jboolean moucheOn, jboolean trompOn,
                       jboolean glide, jint crankMode, jfloat buzzThreshold) {
    auto& s = gurdyAt(g);
    s.droneOn = droneOn;
    s.moucheOn = moucheOn;
    s.trompOn = trompOn;
    s.glide = glide;
    s.crankMode = crankMode;
    s.buzzThreshold = buzzThreshold;
}

JNI(void, nSetCrank)(JNIEnv*, jclass, jint g, jboolean touching, jfloat fingerSpeed, jlong lastMoveNanos) {
    auto& s = gurdyAt(g);
    s.fingerSpeed = fingerSpeed;
    s.lastMoveNanos = lastMoveNanos;
    s.touching = touching;
}

JNI(void, nSetSound)(JNIEnv*, jclass, jint g, jint index) {
    gurdyAt(g).preset = std::max(0, std::min(int(index), gurdy::kPresetCount - 1));
}

JNI(void, nCoup)(JNIEnv*, jclass, jint g, jlong untilNanos) { gurdyAt(g).coupUntilNanos = untilNanos; }

JNI(void, nSetHarmonics)(JNIEnv* env, jclass, jint g, jfloatArray levels) {
    auto& s = gurdyAt(g);
    const jsize n = std::min<jsize>(env->GetArrayLength(levels), gurdy::Synth::kHarmonics);
    jfloat buf[gurdy::Synth::kHarmonics];
    env->GetFloatArrayRegion(levels, 0, n, buf);
    for (int i = 0; i < n; i++) s.harmonic[i].store(std::max(0.f, std::min(1.f, buf[i])));
}

JNI(void, nSetSpace)(JNIEnv*, jclass, jint space) {
    const int sp = std::max(0, std::min(int(space), gurdy::Synth::kSpaces - 1));
    for (auto& s : engine()->band.gurdy) s.space = sp;
}

JNI(void, nSetDuo)(JNIEnv*, jclass, jboolean on) { engine()->band.duo = on; }

JNI(void, nLoop)(JNIEnv*, jclass, jint command) { engine()->band.loopCommand(command); }

// {gurdy 0: speed, angle, level, buzz; loop: state, position, seconds, layers; gurdy 1: speed, angle, level, buzz}
JNI(void, nReadState)(JNIEnv* env, jclass, jfloatArray out) {
    auto& b = engine()->band;
    auto& g0 = b.gurdy[0];
    auto& g1 = b.gurdy[1];
    jfloat v[12] = {g0.wheelSpeed.load(), g0.wheelAngle.load(), g0.level.load(), g0.buzz.load(),
                    float(b.loopState.load()), b.loopPosition.load(), b.loopSeconds.load(),
                    float(b.loopLayers.load()),
                    g1.wheelSpeed.load(), g1.wheelAngle.load(), g1.level.load(), g1.buzz.load()};
    env->SetFloatArrayRegion(out, 0, std::min<jsize>(12, env->GetArrayLength(out)), v);
}
