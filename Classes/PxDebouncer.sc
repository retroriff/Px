PxDebouncer {
  classvar <>current;
  classvar <pendingSyncs;
  classvar <queue;
  var <>fxList;
  var <>isFullDeclaration;
  var <original;
  var <pattern;
  var pending;
  var scheduled;

  *initClass {
    pendingSyncs = 0;
    queue = IdentitySet.new;
  }

  init { |number, capturedPattern|
    fxList = List.new;
    isFullDeclaration = false;
    original = number;
    pattern = capturedPattern;
    pending = List.new;
    scheduled = false;
  }

  *new { |number, capturedPattern|
    ^super.new.init(number, capturedPattern)
  }

  *flush {
    queue.copy.do { |debouncer|
      debouncer.commit
    };
  }

  *prResetSyncs {
    pendingSyncs = 0;
  }

  commit {
    var pairs = [];
    var activate, applyFx, capturedFxList, capturedIsFullDeclaration, id, previous, result, wasPaused, wasStopped;

    if (pending.size == 0 and: { fxList.size == 0 } and: { isFullDeclaration.not })
    { ^this };

    id = pattern !? { pattern[\id] };
    pairs = pending.flatten;
    capturedFxList = fxList;
    capturedIsFullDeclaration = isFullDeclaration;

    if (id.notNil and: { capturedIsFullDeclaration.not }) {
      previous = Px.prPendingSoundfont(id);

      if (previous.notNil) {
        capturedFxList = (previous[\effects] ?? []) ++ capturedFxList;
        capturedIsFullDeclaration = previous[\full] ?? false;
      };
    };

    pending.clear;
    fxList = List.new;
    isFullDeclaration = false;
    queue.remove(this);

    if (this === current)
    { current = nil };

    wasPaused = Px.pausedPatterns.includes(id);
    wasStopped = Px.stoppedPatterns.includes(id);
    activate = {
      if (capturedIsFullDeclaration and: { id.notNil }) {
        Px.pausedPatterns.remove(id);
        Px.stoppedPatterns.remove(id);
      };
    };

    if (capturedIsFullDeclaration and: { id.notNil })
    { Px.prResetSoundfontBrowser(id) };

    activate.value;

    applyFx = {
      if (pattern.notNil and: {
        Pdef.at(pattern[\id]).notNil
        and: { Pdef.at(pattern[\id]).source.notNil }
      }) {
        var capturedId = pattern[\id];
        var capturedPreviousFx = Fx.prFxNames(capturedId);
        var capturedGeneration = Fx.generation;

        pendingSyncs = pendingSyncs + 1;

        fork {
          Server.default.sync;

          if (capturedGeneration == Fx.generation) {
            Px.prApplyFx(capturedId, capturedFxList, capturedIsFullDeclaration, capturedPreviousFx);
            pendingSyncs = (pendingSyncs - 1).max(0);
          };
        };
      };
    };
    result = original.prUpdatePattern(pairs, pattern);

    if (result === false) {
      var request = Px.prPendingSoundfont(id);

      if (wasPaused)
      { Px.pausedPatterns.add(id) };

      if (wasStopped)
      { Px.stoppedPatterns.add(id) };

      if (request.notNil) {
        request.putAll((activate: activate, after: applyFx, effects: capturedFxList, full: capturedIsFullDeclaration));
      };
    } {
      applyFx.value;
    };
  }

  enqueue { |pair|
    pending.add(pair);
    this.prSchedule;
  }

  prSchedule {
    queue.add(this);

    if (scheduled.not) {
      scheduled = true;

      AppClock.sched(0, {
        this.commit;
        scheduled = false;
        nil
      });
    };
  }

  prTakePending {
    var taken = pending.copy;
    pending.clear;
    queue.remove(this);
    ^taken;
  }

  printOn { |stream|
    original.printOn(stream);
  }
}
