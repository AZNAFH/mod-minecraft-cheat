package dev.autonoma.gui;

import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Reusable styled widgets built safely atop Fabric/Minecraft Screen APIs.
 */
public final class UiWidgets {

    private UiWidgets() {}

    public static ButtonWidget createToggle(int x, int y, int w, int h, String label,
                                            Supplier<Boolean> getter, Consumer<Boolean> setter) {
        Text initial = formatToggle(label, getter.get());
        return ButtonWidget.builder(initial, btn -> {
            boolean next = !getter.get();
            setter.accept(next);
            btn.setMessage(formatToggle(label, next));
        }).dimensions(x, y, w, h).build();
    }

    private static Text formatToggle(String label, boolean on) {
        return Text.literal(label + ": ")
                .append(Text.literal(on ? "ON" : "OFF").formatted(on ? Formatting.GREEN : Formatting.RED));
    }

    public static SliderWidget createSlider(int x, int y, int w, int h, double initialNorm,
                                            Function<Double, String> formatter, Consumer<Double> onChange) {
        double clamped = Math.max(0.0, Math.min(1.0, initialNorm));
        return new SliderWidget(x, y, w, h, Text.literal(formatter.apply(clamped)), clamped) {
            @Override
            protected void updateMessage() {
                setMessage(Text.literal(formatter.apply(this.value)));
            }

            @Override
            protected void applyValue() {
                onChange.accept(this.value);
            }
        };
    }

    public static ButtonWidget createAction(int x, int y, int w, int h, String label, Runnable action) {
        return ButtonWidget.builder(Text.literal(label), btn -> action.run())
                .dimensions(x, y, w, h)
                .build();
    }
}
