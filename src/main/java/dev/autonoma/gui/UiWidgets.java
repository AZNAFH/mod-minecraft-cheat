package dev.autonoma.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Reusable styled widgets built safely atop Fabric/Minecraft Screen APIs.
 */
public final class UiWidgets {

    private UiWidgets() {}

    public static Button createToggle(int x, int y, int w, int h, String label,
                                            Supplier<Boolean> getter, Consumer<Boolean> setter) {
        Component initial = formatToggle(label, getter.get());
        return Button.builder(initial, btn -> {
            boolean next = !getter.get();
            setter.accept(next);
            btn.setMessage(formatToggle(label, next));
        }).dimensions(x, y, w, h).build();
    }

    private static Component formatToggle(String label, boolean on) {
        return Component.literal(label + ": ")
                .append(Component.literal(on ? "ON" : "OFF").withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    public static AbstractSliderButton createSlider(int x, int y, int w, int h, double initialNorm,
                                            Function<Double, String> formatter, Consumer<Double> onChange) {
        double clamped = Math.max(0.0, Math.min(1.0, initialNorm));
        return new AbstractSliderButton(x, y, w, h, Component.literal(formatter.apply(clamped)), clamped) {
            @Override
            protected void updateMessage() {
                setMessage(Component.literal(formatter.apply(this.value)));
            }

            @Override
            protected void applyValue() {
                onChange.accept(this.value);
            }
        };
    }

    public static Button createAction(int x, int y, int w, int h, String label, Runnable action) {
        return Button.builder(Component.literal(label), btn -> action.run())
                .dimensions(x, y, w, h)
                .build();
    }
}
