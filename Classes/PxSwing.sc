+ Px {
  *prCreateSwing { |pattern, pbindef|
    var clone = pattern[\clone], cloneBeatOffset = clone, cloneCount = 2, cloneEnabled, offset, period, swing = pattern[\swing], swingEnabled = false;

    if (clone.isArray) {
      cloneBeatOffset = clone[0];
      cloneCount = clone[1] ?? 2;
    };

    if (cloneCount.isNumber)
    { cloneCount = cloneCount.asInteger.max(0) }
    { cloneCount = 0 };

    cloneEnabled = cloneCount > 1 and: {
      cloneBeatOffset.isKindOf(Pattern) or: { cloneBeatOffset.isNumber and: { cloneBeatOffset > 0 } }
    };

    if (swing.isNumber) {
      offset = swing;
      period = 1;
    };

    if (swing.isArray) {
      offset = swing[0];
      period = swing[1] ?? 1;
    };

    if (swing.isKindOf(Pattern)) {
      period = 1;
    };

    if (period.isNumber and: { period > 0 }) {
      swingEnabled = swing.isKindOf(Pattern)
        or: { offset.isNumber and: { offset > 0 } };
    };

    if (cloneEnabled.not and: { swingEnabled.not })
    { ^pbindef };

    ^Prout({ |inval|
      var appendEvent, elapsed = 0, queue = List.new, scheduledElapsed = 0, source = pbindef.asStream;
      var cloneStream, sourceEnded = false, swingStream;
      var voiceKeys = #[amp, chan, ctranspose, degree, detune, freq, gtranspose, harmonic, instrument, lag, midinote, mtranspose, note, octave, pan, root, sustain, timingOffset, vel];

      if (cloneBeatOffset.isKindOf(Pattern))
      { cloneStream = cloneBeatOffset.asStream };

      if (swingEnabled and: { swing.isKindOf(Pattern) })
      { swingStream = swing.asStream };

      appendEvent = { |input|
        var channelCount = 1, cloneOffset = 0, cloneStart, currentOffset = 0,
        delayedFrom, delta, dur, event = source.next(input), lag, nextElapsed, 
        nextPeriods, offsets, onsets, periods, selectedCloneCount = cloneCount, 
        start = scheduledElapsed, timingOffset;

        if (event.notNil) {
          dur = event[\dur];

          if (dur.isKindOf(Rest))
          { dur = dur.value };

          if (swingEnabled and: { dur.isNumber }) {
            nextElapsed = elapsed + dur;
            periods = ((elapsed / period) + 0.000001).floor;
            nextPeriods = ((nextElapsed / period) + 0.000001).floor;

            if (periods < nextPeriods) {
              if (swingStream.notNil)
              { currentOffset = swingStream.next(event) }
              { currentOffset = offset };

              if (currentOffset.isNumber and: { currentOffset > 0 })
              { event[\timingOffset] = (event[\timingOffset] ?? 0) + currentOffset };
            };

            elapsed = nextElapsed;
          };

          delta = event.delta;

          if (delta.isKindOf(Rest))
          { delta = delta.value };

          if (delta.isNumber)
          { scheduledElapsed = scheduledElapsed + delta };

          lag = event[\lag] ?? 0;
          timingOffset = event[\timingOffset] ?? 0;

          voiceKeys.do { |key|
            var value = event[key];

            if (value.isArray)
            { channelCount = channelCount.max(value.size) };
          };

          if (cloneEnabled and: { this.prSwingEventAudible(event) }) {
            if (cloneStream.notNil)
            { cloneOffset = cloneStream.next(event) }
            { cloneOffset = cloneBeatOffset };

            if (cloneOffset.isArray) {
              selectedCloneCount = cloneOffset[1] ?? 2;
              cloneOffset = cloneOffset[0];
            };

            if (selectedCloneCount.isNumber)
            { selectedCloneCount = selectedCloneCount.asInteger.max(0) }
            { selectedCloneCount = 0 };

            if (cloneOffset.isNumber and: { cloneOffset > 0 } and: { selectedCloneCount > 1 }) {
              cloneStart = channelCount;
              voiceKeys.do { |key|
                var value = event[key];

                if (value.isArray)
                { event[key] = value.wrapExtend(channelCount) };
              };

              lag = event[\lag] ?? 0;
              timingOffset = event[\timingOffset] ?? 0;
              offsets = Array.fill(channelCount, { |index|
                var value = timingOffset;

                if (timingOffset.isArray)
                { value = timingOffset.wrapAt(index) };

                value;
              });
              timingOffset = Array.fill(selectedCloneCount, { |repeatIndex|
                offsets.collect { |value| value + (cloneOffset * repeatIndex) };
              }).flatten;
              event[\timingOffset] = timingOffset;
              channelCount = channelCount * selectedCloneCount;
            };
          };

          if (currentOffset.isNumber and: { currentOffset > 0 })
          { delayedFrom = 0 }
          { delayedFrom = cloneStart };

          onsets = Array.fill(channelCount, { |index|
            var lagValue = lag, onset, value = timingOffset;

            if (lag.isArray)
            { lagValue = lag.wrapAt(index) };

            if (timingOffset.isArray)
            { value = timingOffset.wrapAt(index) };

            if (value.isNumber and: { lagValue.isNumber })
            { onset = start + value + (lagValue * TempoClock.default.tempo) };

            onset;
          });

          queue.add((cloneStart: cloneStart, delayedFrom: delayedFrom, event: event, onsets: onsets));
        };

        event;
      };

      appendEvent.(inval);

      while { queue.notEmpty } {
        var current = queue.first;

        if (current[\delayedFrom].notNil and: { this.prSwingEventAudible(current[\event]) }) {
          var amp, collisions, future = Array.new;
          var maxOnset = current[\onsets].select(_.isNumber).maxItem;

          if (maxOnset.notNil) {
            while { sourceEnded.not and: { scheduledElapsed <= (maxOnset + 0.000001) } } {
              if (appendEvent.(inval).isNil)
              { sourceEnded = true };
            };

            if (queue.size > 1)
            { future = queue.copyRange(1, queue.size - 1) };

            collisions = current[\onsets].collect { |onset, index|
              var collides = false, previousCopyEnd;

              if (index >= current[\delayedFrom]
                and: { onset.isNumber }
                and: { this.prSwingEventAudible(current[\event], index) }) {
                if (current[\cloneStart].notNil and: { index >= current[\cloneStart] }) {
                  previousCopyEnd = index - (index % current[\cloneStart]) - 1;
                  collides = (0 .. previousCopyEnd).any { |previousIndex|
                    var previousOnset = current[\onsets][previousIndex];

                    previousOnset.isNumber
                    and: { (previousOnset - onset).abs < 0.000001 }
                    and: { this.prSwingEventAudible(current[\event], previousIndex) };
                  };
                };

                if (collides.not) {
                  collides = future.any { |next|
                    next[\onsets].any { |nextOnset, nextIndex|
                      nextOnset.isNumber
                      and: { (nextOnset - onset).abs < 0.000001 }
                      and: { this.prSwingEventAudible(next[\event], nextIndex) };
                    };
                  };
                };
              };

              collides;
            };

            if (collisions.any { |collision| collision }) {
              if (collisions.every { |collision| collision })
              { current[\event][\type] = \rest }
              {
                amp = current[\event][\amp] ?? defaultAmp;
                current[\event][\amp] = collisions.collect { |collision, index|
                  var value = amp;

                  if (amp.isArray)
                  { value = amp.wrapAt(index) };

                  if (collision)
                  { value = 0 };

                  value;
                };
              };
            };
          };
        };

        inval = current[\event].yield;
        queue.removeAt(0);

        if (queue.isEmpty and: { sourceEnded.not }) {
          if (appendEvent.(inval).isNil)
          { sourceEnded = true };
        };
      };
    });
  }

  *prSwingAmpAudible { |amp|
    if (amp.isKindOf(Rest))
    { ^false };

    if (amp.isNumber)
    { ^amp != 0 };

    ^true;
  }

  *prSwingEventAudible { |event, index|
    var amp = event[\amp];

    if (event[\type] == \rest or: { event[\dur].isKindOf(Rest) })
    { ^false };

    if (amp.isArray) {
      if (index.isNumber)
      { ^this.prSwingAmpAudible(amp.wrapAt(index)) };

      ^amp.any { |value| this.prSwingAmpAudible(value) };
    };

    ^this.prSwingAmpAudible(amp);
  }
}
