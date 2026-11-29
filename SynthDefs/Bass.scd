(
SynthDef(\bass, {
	|out = 0, freq = 32.7, gate = 1, atk = 0.01, decay = 0.08,
	level = 0.65, rel = 0.1, filterDecay = 0.31, drive = 3,
	amp = 0.3, pan = 0, cutoff = 180, envAmount = 600|

	var ampComp, body, env, filterEnv, fundamental, sig, subMix, subOctave;

	env = EnvGen.kr(
		Env.adsr(atk, decay, level, rel, curve: [-4, -2, -5]),
		gate,
		doneAction: 2
	);

	filterEnv = EnvGen.kr(
		Env(
			[0, 1, 0.2, 0],
			[atk, decay, filterDecay],
			[-4, -3, -5]
		)
	);

	fundamental = SinOsc.ar(freq);

	subOctave = SinOsc.ar(freq / 2);

	subMix = freq.explin(
		32.7,
		261.6,
		0,
		0.35
	).clip(0, 0.35);

	fundamental = (
		(fundamental * (1 - subMix))
		+
		(subOctave * subMix)
	);

	body = Saw.ar(freq * 2) * 0.12;

	body = LPF.ar(
		body,
		cutoff + (filterEnv * envAmount)
	);

	sig = (fundamental + body) * env;

	sig = (sig * drive).tanh;

	ampComp = (32.7 / freq).pow(1).clip(0.4, 1);

	sig = sig * amp * ampComp * 2;

	Out.ar(out, Pan2.ar(sig, pan));
}).add;

SynthDef(\prophetBass, {
    |out=0, freq=55, gate=1, amp=0.25, pan=0,
     cutoff=180, resonance=0.1, envAmt=800,
     fAtk=0.002, fDec=0.1, fSus=0.08, fRel=0.12,
     atk=0.005, dec=0.15, sus=0.7, rel=0.12,
     detune=3, oscMix=0.35, pw=0.48,
     pulseMix=0.35, keyTrack=0.4,
     drive=1.3, glide=0.01|

    var f, fA, fB;
    var oscA, oscB, sig;
    var filterEnv, ampEnv;
    var cf, rq;

    // Frequency and glide
    f = Lag.kr(freq, glide);

    // Independent analog oscillator drift
    fA = f * (
        1 + LFNoise2.kr(0.23).range(-0.0005, 0.0005)
    );

    fB = f * (2 ** (detune / 1200)) * (
        1 + LFNoise2.kr(0.17).range(-0.0007, 0.0007)
    );

    // VCO A: sawtooth + variable pulse
    oscA = (
        Saw.ar(fA) * (1 - pulseMix)
    ) + (
        Pulse.ar(fA, pw.clip(0.05, 0.95)) * pulseMix
    );

    // VCO B: sawtooth + slight triangle component
    oscB = (
        Saw.ar(fB) * 0.85
    ) + (
        LFTri.ar(fB) * 0.15
    );

    // Oscillator mixer
    sig = (
        oscA * (1 - oscMix)
    ) + (
        oscB * oscMix
    );

    // Filter ADSR
    filterEnv = EnvGen.kr(
        Env.adsr(fAtk, fDec, fSus, fRel),
        gate
    );

    // Cutoff modulation + keyboard tracking
    cf = (
        cutoff + (filterEnv * envAmt)
    ) * (
        (f / 55).pow(keyTrack)
    );

    cf = cf.clip(30, 18000);

    // Resonance
    rq = resonance.clip(0, 1).linexp(
        0, 1, 0.9, 0.12
    );

    // Gentle analog-style input saturation
    sig = (sig * 1.25).tanh;

    // Approximate 24 dB/oct resonant low-pass
    sig = RLPF.ar(sig, cf, rq);
    sig = LPF.ar(sig, cf);

    // Output saturation
    sig = (sig * drive).tanh / drive.max(1);

    // Amplifier ADSR
    ampEnv = EnvGen.kr(
        Env.adsr(atk, dec, sus, rel),
        gate,
        doneAction: 2
    );

    sig = LeakDC.ar(sig);

    Out.ar(out, Pan2.ar(sig * ampEnv * amp, pan));
}).add;

SynthDef(\prophetBassElectro, {
    |out=0, freq=55, gate=1, amp=0.3, pan=0,
     cutoff=200, envAmt=200, resonance=0,
     pw=0.38, sawMix=0.15,
     atk=0.01, dec=0.18, sus=0.7, rel=0.08,
     fAtk=0.012, fDec=0.09, fSus=0.08, fRel=0.08,
     keyTrack=0.35, glide=0|

    var ampEnv, cf, f, filterEnv, osc, rq, sig;

    f = Lag.kr(freq, glide);

    osc = (
        Pulse.ar(f, pw.clip(0.05, 0.95)) * (1 - sawMix)
    ) + (
        Saw.ar(f) * sawMix
    );

    filterEnv = EnvGen.kr(
        Env.adsr(fAtk, fDec, fSus, fRel, curve: -2),
        gate
    );

    cf = (
        cutoff + (filterEnv * envAmt)
    ) * (
        (f / 55).pow(keyTrack)
    );

    cf = cf.clip(40, 12000);

    rq = resonance.clip(0, 1).linlin(
        0, 1, 0.85, 0.12
    );

    sig = RLPF.ar(osc, cf, rq);
    sig = HPF.ar(sig, 45);

    ampEnv = EnvGen.kr(
        Env.adsr(atk, dec, sus, rel, curve: -2),
        gate,
        doneAction: 2
    );

    sig = LeakDC.ar(sig);

    Out.ar(out, Pan2.ar(sig * ampEnv * amp, pan));
}).add;
)
