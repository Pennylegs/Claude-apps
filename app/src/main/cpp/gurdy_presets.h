// Instrument voices. Every voice keeps the hurdy-gurdy way of playing (the wheel drives
// the volume, drones under a melody, a buzz on fast "coups"), but changes the tone:
// waveform, filter, body resonance, drive and effects.
//
// The order must match SOUND_NAMES in GurdyView.java.
#pragma once

namespace gurdy {

enum Wave { kSaw = 0, kPulse = 1, kOrgan = 2, kSuperSaw = 3, kSine = 4 };

struct Preset {
    const char* name;
    int wave;
    float pulseWidth;      // kPulse: 0.5 = square, smaller = thinner, more nasal
    float detuneCents;     // between the paired strings of each course
    float cutoffBase, cutoffRange, resonance;  // low-pass: base + range * wheel level, Q
    float bodyF[3], bodyQ[3], bodyG[3], bodyDry;  // body / cabinet / vowel resonances
    float bowNoise;        // rosin scratch
    float drive, outGain;  // saturation into tanh, and level after it
    float buzz, rattle;    // trompette buzz strength (0 = no dog) and its noise
    float vibDepth, vibRate;          // pitch vibrato (fraction of pitch, Hz)
    float attack, release;            // how fast the sound follows the wheel (s)
    float melGain, droneGain, moucheGain, trompGain;
    float click;           // knock of the key tangent hitting the string
    float sympathetic;     // resonating sympathetic strings
    float delayMix, delayTime, delayFeedback;
    float reverbMix, reverbSize;
    float cabinet;         // low-pass after the drive, Hz (0 = off), like a guitar speaker
    float overtone;        // 1 = the first body resonance tracks a harmonic of the melody (throat singing)
};

// clang-format off
static const Preset kPresets[] = {
    // Gurdy: the acoustic instrument (the v1/v2 sound, plus a little room and string sympathy)
    {"Gurdy", kSaw, 0.5f, 2.8f, 900, 4200, 0.6f,
     {290, 1050, 2900}, {2.0f, 2.5f, 2.2f}, {0.9f, 0.55f, 0.35f}, 0.65f,
     0.05f, 1.15f, 0.88f, 1.0f, 0.45f, 0, 0, 0.012f, 0.012f,
     0.55f, 0.40f, 0.28f, 0.42f, 0.25f, 0.12f, 0, 0.3f, 0, 0.12f, 0.8f},

    // Electric: overdriven pickup gurdy, wah-like filter that opens with wheel speed, echo
    {"Electric", kSaw, 0.5f, 6.0f, 500, 5200, 2.4f,
     {120, 1800, 3600}, {0.7f, 1.0f, 2.0f}, {0.5f, 0.6f, 0.2f}, 0.6f,
     0.02f, 5.0f, 0.33f, 1.3f, 0.7f, 0, 0, 0.010f, 0.030f,
     0.60f, 0.45f, 0.30f, 0.50f, 0.10f, 0, 0.25f, 0.33f, 0.35f, 0.18f, 0.82f, 3800},

    // Pipes: reedy chanter over loud drones; the bag keeps sounding briefly after you stop
    {"Pipes", kPulse, 0.30f, 1.5f, 1500, 3000, 0.8f,
     {600, 1500, 3200}, {1.5f, 2.0f, 2.0f}, {0.6f, 0.5f, 0.3f}, 0.6f,
     0.015f, 1.6f, 0.60f, 0, 0, 0, 0, 0.040f, 0.350f,
     0.55f, 0.50f, 0.35f, 0.30f, 0.05f, 0, 0, 0.3f, 0, 0.25f, 0.85f},

    // Organ: drawbar tones with a rotating-speaker wobble and key click; the wheel is the bellows
    {"Organ", kOrgan, 0.5f, 1.0f, 3000, 3000, 0.5f,
     {500, 1500, 3000}, {1, 1, 1}, {0, 0, 0}, 1.0f,
     0, 1.0f, 0.80f, 0, 0, 0.0025f, 6.2f, 0.020f, 0.060f,
     0.50f, 0.45f, 0.30f, 0.25f, 0.15f, 0, 0, 0.3f, 0, 0.30f, 0.88f},

    // Nyckel: keyed fiddle with a ring of sympathetic strings that shimmer after each note
    {"Nyckel", kSaw, 0.5f, 3.0f, 1400, 5500, 0.7f,
     {350, 1200, 3300}, {2.0f, 2.5f, 2.5f}, {0.8f, 0.6f, 0.45f}, 0.6f,
     0.07f, 1.2f, 0.85f, 0, 0, 0.0015f, 5.0f, 0.030f, 0.150f,
     0.55f, 0.30f, 0.25f, 0.25f, 0.30f, 0.45f, 0, 0.3f, 0, 0.22f, 0.85f},

    // Synth: detuned supersaw through a resonant filter swept by the wheel, with echo
    {"Synth", kSuperSaw, 0.5f, 8.0f, 300, 6000, 3.0f,
     {500, 1500, 3000}, {1, 1, 1}, {0, 0, 0}, 1.0f,
     0, 1.4f, 0.72f, 0.8f, 0.2f, 0.002f, 5.5f, 0.010f, 0.250f,
     0.55f, 0.40f, 0.30f, 0.35f, 0, 0, 0.30f, 0.375f, 0.45f, 0.25f, 0.88f},

    // Choir: a buzzy source shaped into an "aah" vowel, singing over hummed drones
    {"Choir", kPulse, 0.15f, 6.0f, 2500, 2500, 0.5f,
     {730, 1090, 2440}, {6.0f, 7.0f, 8.0f}, {1.2f, 0.9f, 0.5f}, 0.15f,
     0, 1.0f, 1.50f, 0, 0, 0.004f, 5.2f, 0.060f, 0.250f,
     0.55f, 0.40f, 0.30f, 0.30f, 0, 0, 0, 0.3f, 0, 0.35f, 0.90f},

    // Sitar: very thin, bright plucked-bowed tone over a gourd, with a big ring of sympathetic strings
    {"Sitar", kPulse, 0.08f, 2.0f, 2500, 5000, 0.7f,
     {210, 900, 3500}, {2.0f, 3.0f, 3.0f}, {0.7f, 0.5f, 0.6f}, 0.55f,
     0.03f, 1.3f, 1.40f, 0, 0, 0, 0, 0.015f, 0.200f,
     0.55f, 0.35f, 0.25f, 0.25f, 0.35f, 0.70f, 0, 0.3f, 0, 0.18f, 0.82f},

    // Accordion: two reeds per note tuned apart for that wavering "musette" sound; the wheel is the bellows
    {"Accordion", kPulse, 0.42f, 14.0f, 1800, 3000, 0.7f,
     {400, 1200, 2800}, {1.5f, 2.0f, 2.0f}, {0.5f, 0.5f, 0.3f}, 0.7f,
     0.01f, 1.3f, 0.57f, 0, 0, 0, 0, 0.030f, 0.080f,
     0.55f, 0.45f, 0.32f, 0.30f, 0.20f, 0, 0, 0.3f, 0, 0.15f, 0.80f},

    // Glass: pure sine tones that swell and fade slowly; the best canvas for the harmonic drawbars
    {"Glass", kSine, 0.5f, 4.0f, 6000, 2000, 0.5f,
     {800, 2000, 4000}, {1, 1, 1}, {0, 0, 0}, 1.0f,
     0, 1.0f, 0.85f, 0, 0, 0.002f, 4.5f, 0.150f, 0.600f,
     0.60f, 0.40f, 0.30f, 0.25f, 0, 0.25f, 0.20f, 0.45f, 0.40f, 0.40f, 0.90f},

    // Throat: overtone singing. A sharp resonance picks out one harmonic of the melody;
    // spin faster and it climbs the harmonic series (3rd up to 11th)
    {"Throat", kSaw, 0.5f, 0.5f, 4000, 2000, 0.5f,
     {500, 1600, 2600}, {18.0f, 4.0f, 5.0f}, {5.0f, 0.12f, 0.08f}, 0.025f,
     0, 1.0f, 4.20f, 0, 0, 0.001f, 4.0f, 0.080f, 0.300f,
     0.60f, 0.45f, 0.35f, 0.25f, 0, 0, 0, 0.3f, 0, 0.35f, 0.90f, 0, 1},
};
// clang-format on

static constexpr int kPresetCount = int(sizeof(kPresets) / sizeof(kPresets[0]));

}  // namespace gurdy
