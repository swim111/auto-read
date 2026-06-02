package com.example.autoread;

import com.mojang.logging.LogUtils;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

public class AutoReadConfigScreen extends Screen {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long DEBOUNCE_MS = 300;
    private final Screen parent;
    private AbstractSliderButton lastHoveredSlider;
    private long lastDragSpeakMs;

    public AutoReadConfigScreen(Screen parent) {
        super(Component.literal("Auto Read 设置"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        DebugLog.log("ConfigScreen.init: w=" + width + " h=" + height);
        super.init();
        int w = 200;
        int cx = (width - w) / 2;
        int y = 50;

        try {
            addRenderableWidget(new SpeedSlider(cx, y, w, 20, this));
        } catch (Exception e) {
            LOGGER.error("Failed to add SpeedSlider", e);
        }

        y += 30;
        try {
            addRenderableWidget(new VolumeSlider(cx, y, w, 20, this));
        } catch (Exception e) {
            LOGGER.error("Failed to add VolumeSlider", e);
        }

        y += 30;
        addRenderableWidget(Button.builder(
                Component.literal("朗读: " + (AutoReadMod.enabled ? "开启" : "关闭")),
                btn -> {
                    AutoReadMod.enabled = !AutoReadMod.enabled;
                    btn.setMessage(Component.literal("朗读: " + (AutoReadMod.enabled ? "开启" : "关闭")));
                })
                .pos(cx, y)
                .width(w)
                .build());

        y += 30;
        addRenderableWidget(Button.builder(
                Component.literal("完成"),
                btn -> {
                    if (minecraft != null) minecraft.setScreen(parent);
                })
                .pos(cx, y)
                .width(w)
                .build());
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public void mouseMoved(double mx, double my) {
        super.mouseMoved(mx, my);

        AbstractSliderButton hovered = findSlider(mx, my);
        if (hovered == lastHoveredSlider) return;

        lastHoveredSlider = hovered;
        lastDragSpeakMs = 0;

        if (hovered == null) return;
        if (hovered instanceof SpeedSlider) {
            TTSManager.speak(speedText() + "倍");
        } else {
            TTSManager.speak(String.valueOf(Math.round(TTSManager.getVolume() * 100)));
        }
    }

    void onSliderDrag(AbstractSliderButton slider) {
        long now = System.currentTimeMillis();
        if (now - lastDragSpeakMs >= DEBOUNCE_MS) {
            lastDragSpeakMs = now;
            if (slider instanceof SpeedSlider) {
                TTSManager.speak(speedText());
            } else {
                TTSManager.speak(String.valueOf(Math.round(TTSManager.getVolume() * 100)));
            }
        }
    }

    private static String speedText() {
        float s = TTSManager.getSpeed();
        if (s == (int) s) return String.valueOf((int) s);
        return String.format("%.1f", s);
    }

    private AbstractSliderButton findSlider(double mx, double my) {
        for (GuiEventListener child : children()) {
            if (child instanceof AbstractSliderButton s && s.isMouseOver(mx, my)) {
                return s;
            }
        }
        return null;
    }

    private static class SpeedSlider extends AbstractSliderButton {
        private final AutoReadConfigScreen owner;

        SpeedSlider(int x, int y, int w, int h, AutoReadConfigScreen owner) {
            super(x, y, w, h, Component.empty(),
                    (TTSManager.getSpeed() - 0.5f) / 1.5f);
            this.owner = owner;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal("语速: " + String.format("%.1f", TTSManager.getSpeed()) + " 倍"));
        }

        @Override
        protected void applyValue() {
            TTSManager.setSpeed((float) (0.5 + value * 1.5));
            updateMessage();
            owner.onSliderDrag(this);
        }
    }

    private static class VolumeSlider extends AbstractSliderButton {
        private final AutoReadConfigScreen owner;

        VolumeSlider(int x, int y, int w, int h, AutoReadConfigScreen owner) {
            super(x, y, w, h, Component.empty(), TTSManager.getVolume());
            this.owner = owner;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal("音量: " + Math.round(TTSManager.getVolume() * 100) + "%"));
        }

        @Override
        protected void applyValue() {
            TTSManager.setVolume((float) value);
            updateMessage();
            owner.onSliderDrag(this);
        }
    }
}
