(
SynthDef(\playSoundfont, {
  |out = 0, amp = 1, pan = 0, rightPan = 1, stereo = 0, gate = 1, left = 0, right = 0, ratio = 1,
  mode = 0, loopStart = 0, loopEnd = 1, delay = 0, attack = 0.001, hold = 0,
  decay = 0.001, sustainCB = 0, release = 0.01, sustainSeconds = -1|

  var attackPhase, elapsed, env, frames, heldGain, leftSignal, loopLength, loopPhase;
  var phase, releaseDb, released, releaseElapsed, releasePhase, rightSignal, signal, step;
  step = BufRateScale.ir(left) * ratio;
  frames = BufFrames.ir(left);
  elapsed = Sweep.ar(0, step * SampleRate.ir);
  attackPhase = elapsed.min(frames);
  loopLength = (loopEnd - loopStart).max(1);
  loopPhase = Phasor.ar(0, step, 0, loopLength);
  loopPhase = (loopPhase - loopStart.mod(loopLength)).wrap(0, loopLength) + loopStart;
  phase = Select.ar((mode > 0) * (elapsed >= loopStart), [attackPhase, loopPhase]);
  released = (gate <= 0).max((sustainSeconds >= 0) * (Sweep.ar(0, 1) >= sustainSeconds.max(SampleDur.ir)));
  releaseElapsed = Sweep.ar(released, 1);
  releasePhase = Latch.ar(phase, released) + (releaseElapsed * step * SampleRate.ir);
  phase = Select.ar((mode |==| 3) * released, [phase, releasePhase]);
  FreeSelf.kr(A2K.kr(phase >= frames));
  phase = phase.clip(0, frames - 1);
  leftSignal = BufRd.ar(1, left, phase, 0, 2);
  rightSignal = BufRd.ar(1, right, phase, 0, 2);
  signal = Pan2.ar(leftSignal, pan) + Pan2.ar(rightSignal, rightPan, stereo);
  heldGain = EnvGen.ar(Env([0, 0, 1, 1, (sustainCB * -0.1).dbamp],
    [delay, attack, hold, decay * sustainCB / 1000], [\lin, \lin, \lin, \exp]));
  releaseDb = Latch.ar(heldGain.max(0.00001).ampdb, released)
    - (releaseElapsed * 100 / release.max(SampleDur.ir));
  FreeSelf.kr(A2K.kr(released * (releaseDb <= -100)));
  env = Select.ar(released, [heldGain, releaseDb.clip(-100, 0).dbamp]);
  Out.ar(out, signal * env * amp);
}).add;
)
