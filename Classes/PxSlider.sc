PxSlider : Pattern {
  var <currentValue, <upperBound;

  *new { |initial, min, max|
    var spec;

    if ([initial, min, max].any { |number|
      number.isNumber.not or: { (number.abs < inf).not }
    } or: { min >= max }) {
      Error("slider requires a finite value and finite bounds with min < max").throw;
    };

    spec = ControlSpec(min, max, default: initial.clip(min, max));
    ^super.newCopyArgs(spec.default, max).prOpen(spec);
  }

  *prValue { |input|
    if (input.isKindOf(this)) { ^input.currentValue };
    ^input;
  }

  asStream {
    ^FuncStream({ currentValue });
  }

  prOpen { |spec|
    {
      var bounds, font = Font.sansSerif(13), label = "Value", labelPadding = 4;
      var margin = 12, origin, slider, sliderSize = 300@24, window;

      window = Window("", Rect(0, 0, sliderSize.x + (margin * 2), sliderSize.y + (margin * 2)));

      slider = EZSlider(
        window,
        Rect(margin, margin, sliderSize.x, sliderSize.y),
        label,
        spec,
        { |control|
          currentValue = control.value;
          Fx.prUpdateSlider(this);
        },
        currentValue,
        labelWidth: label.bounds(font).width.ceil + labelPadding
      );
      slider.font_(font);
      slider.labelView.align_(\left);
      slider.view.resize_(2);

      slider.setColors(
        stringColor: Color.white,
        sliderBackground: Px.prControlBgColor,
        numBackground: Px.prControlBgColor,
        numStringColor: Color.white,
        numNormalColor: Color.white,
        numTypingColor: Color.cyan,
        knobColor: Px.prPrimaryColor,
        background: Px.prWindowBgColor
      );
      window.background_(Px.prWindowBgColor);

      bounds = window.bounds;
      origin = Px.prMouseOrigin(bounds.width, bounds.height);
      window.bounds_(bounds.moveTo(origin.x, origin.y));
      window.name_(this.prWindowTitle);
      window.front;
      SkipJack({
        var title = this.prWindowTitle;

        if (window.name != title) { window.name_(title) };
      }, 0.3, { window.isClosed }, "PxSlider", AppClock);
    }.defer;

    ^this;
  }

  prWindowTitle {
    var labels = Set.new;

    Px.lastFormatted.keysValuesDo { |id, pattern|
      pattern.keysValuesDo { |key, source|
        if (key != \durStep and: { this.prMatchesSource(source) }) {
          var control = if (key == \midinote) { \note } { key };
          labels.add(id.asString ++ " · " ++ control.asString);
        };
      };
    };

    Fx.prSliderTargetsDo(this, { |id, fx, index|
      var control = \mix, names;

      if (index.notNil) {
        names = Fx.effects[fx] !? { |effect| effect.def.argNames };
        control = (names !? { names[index] }) ?? { "arg " ++ (index + 1) };
      };

      labels.add(id.asString ++ " · " ++ fx.asString ++ "." ++ control.asString);
    });

    if (labels.isEmpty) { ^"Px Slider (unassigned)" };

    ^labels.asArray.sort.join(" / ");
  }

  prMatchesSource { |source|
    if (source === this) { ^true };

    if (source.isKindOf(FilterPattern))
    { ^this.prMatchesSource(source.pattern) };

    if (source.isKindOf(ListPattern))
    { ^source.list.any { |item| this.prMatchesSource(item) } };

    ^false;
  }

  printOn { |stream|
    currentValue.printOn(stream);
  }
}
