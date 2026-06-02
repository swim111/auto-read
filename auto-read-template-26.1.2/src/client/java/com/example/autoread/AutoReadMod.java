package com.example.autoread;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.logging.LogUtils;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_I;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_O;

public class AutoReadMod implements ClientModInitializer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private String currentHoveredName = "";
    static boolean enabled = true;

    private static KeyMapping comboKey1;
    private static KeyMapping comboKey2;
    private boolean comboWasActive;

    private Level cachedLevel;
    private List<CreativeModeTab> cachedTabs;

    private Slot lastSlot;
    private ItemStack lastStack;
    private boolean pauseButtonAdded;

    @Override
    public void onInitializeClient() {
        DebugLog.log("onInitializeClient: START");

        comboKey1 = new KeyMapping(
                "key.auto-read.combo1",
                InputConstants.Type.KEYSYM,
                GLFW_KEY_O,
                new KeyMapping.Category(Identifier.parse("auto-read:key")));
        comboKey2 = new KeyMapping(
                "key.auto-read.combo2",
                InputConstants.Type.KEYSYM,
                GLFW_KEY_I,
                new KeyMapping.Category(Identifier.parse("auto-read:key")));
        DebugLog.log("Keybindings registered");

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            DebugLog.log("Commands registered");
            dispatcher.register(literal("read")
                .then(literal("open")
                    .executes(context -> {
                        enabled = true;
                        context.getSource().sendFeedback(
                            Component.literal("朗读已开启"));
                        return 1;
                    })
                )
                .then(literal("close")
                    .executes(context -> {
                        enabled = false;
                        currentHoveredName = "";
                        lastSlot = null;
                        lastStack = null;
                        context.getSource().sendFeedback(
                            Component.literal("朗读已关闭"));
                        return 1;
                    })
                )
                .then(literal("speed")
                    .executes(context -> {
                        context.getSource().sendFeedback(
                            Component.literal("语速: " + String.format("%.1f", TTSManager.getSpeed()) + " 倍"));
                        return 1;
                    })
                    .then(argument("value", FloatArgumentType.floatArg(0.5f, 2.0f))
                        .executes(context -> {
                            float val = FloatArgumentType.getFloat(context, "value");
                            TTSManager.setSpeed(val);
                            context.getSource().sendFeedback(
                                Component.literal("语速已设为: " + String.format("%.1f", val) + " 倍"));
                            return 1;
                        })
                    )
                )
                .then(literal("volume")
                    .executes(context -> {
                        context.getSource().sendFeedback(
                            Component.literal("音量: " + Math.round(TTSManager.getVolume() * 100) + "%"));
                        return 1;
                    })
                    .then(argument("value", FloatArgumentType.floatArg(0.0f, 1.0f))
                        .executes(context -> {
                            float val = FloatArgumentType.getFloat(context, "value");
                            TTSManager.setVolume(val);
                            context.getSource().sendFeedback(
                                Component.literal("音量已设为: " + Math.round(val * 100) + "%"));
                            return 1;
                        })
                    )
                )
            );
        }
        );

        DebugLog.log("onInitializeClient: commands done, registering screen events");

        ScreenEvents.BEFORE_INIT.register((client, screen, sw, sh) -> {
            if (!(screen instanceof AbstractContainerScreen<?> cs)) return;
            ScreenEvents.beforeExtract(screen).register((s, graphics, mx, my, delta) -> {
                Slot slot = cs.hoveredSlot;
                if (slot == null || !slot.hasItem()) return;

                int sx = cs.leftPos + slot.x;
                int sy = cs.topPos + slot.y;
                int size = 16;

                graphics.fill(sx, sy, sx + size, sy + 2, 0xFFFFFF00);
                graphics.fill(sx, sy + size - 2, sx + size, sy + size, 0xFFFFFF00);
                graphics.fill(sx, sy, sx + 2, sy + size, 0xFFFFFF00);
                graphics.fill(sx + size - 2, sy, sx + size, sy + size, 0xFFFFFF00);
            });
        });

        ScreenEvents.AFTER_INIT.register((client, screen, sw, sh) -> {
            if (!(screen instanceof PauseScreen)) return;
            DebugLog.log("AFTER_INIT: PauseScreen w=" + screen.width + " h=" + screen.height
                    + " sw=" + sw + " sh=" + sh);
            if (pauseButtonAdded) {
                boolean found = false;
                for (GuiEventListener w : screen.children()) {
                    if (w instanceof Button b
                            && b.getMessage().getString().contains("Auto Read")) {
                        found = true;
                        break;
                    }
                }
                if (found) {
                    DebugLog.log("AFTER_INIT: button already exists, skipping");
                    return;
                }
                DebugLog.log("AFTER_INIT: pauseButtonAdded=true but button not found in children, re-adding");
            }
            try {
                int bx = screen.width / 2 - 102;
                int by = screen.height - 30;
                Button btn = Button.builder(
                        Component.literal("Auto Read 设置..."),
                        b -> {
                            DebugLog.log("Config button clicked");
                            try {
                                client.setScreen(new AutoReadConfigScreen(screen));
                            } catch (Exception e) {
                                DebugLog.log("Failed to open config screen: " + e);
                                LOGGER.error("Failed to open config screen", e);
                            }
                        })
                        .pos(bx, by)
                        .width(204)
                        .build();
                screen.addRenderableWidget(btn);
                pauseButtonAdded = true;
                DebugLog.log("AFTER_INIT: button added at x=" + bx + " y=" + by);
            } catch (Exception e) {
                DebugLog.log("AFTER_INIT: FAILED to add button: " + e);
                LOGGER.error("Failed to add Auto Read button to pause screen", e);
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Screen screen = client.screen;
            if (screen == null) {
                if (!currentHoveredName.isEmpty()) {
                    currentHoveredName = "";
                }
                lastSlot = null;
                lastStack = null;

                boolean comboActive = comboKey1.isDown() && comboKey2.isDown();
                if (comboActive && !comboWasActive && enabled) {
                    DebugLog.log("combo pressed, reading crosshair");
                    readCrosshairTarget(client);
                }
                comboWasActive = comboActive;
                return;
            }

            if (screen instanceof AbstractContainerScreen<?> cs) {
                if (!cs.getMenu().getCarried().isEmpty()) {
                    currentHoveredName = "";
                    lastSlot = null;
                    lastStack = null;
                    return;
                }
                if (cs instanceof CreativeModeInventoryScreen creativeScreen) {
                    if (readTabHover(client, creativeScreen)) return;
                }
                readSlotHover(cs);
            } else if (!currentHoveredName.isEmpty()) {
                currentHoveredName = "";
                lastSlot = null;
                lastStack = null;
            }
        });

        DebugLog.log("onInitializeClient: DONE");
    }

    private List<CreativeModeTab> getCachedTabs(Minecraft client) {
        Level level = client.level;
        if (level == null) {
            cachedTabs = null;
            cachedLevel = null;
            return null;
        }
        if (cachedLevel == level && cachedTabs != null) return cachedTabs;

        Registry<CreativeModeTab> tabs = level.registryAccess()
                .lookupOrThrow(Registries.CREATIVE_MODE_TAB);
        List<CreativeModeTab> list = new ArrayList<>();
        for (CreativeModeTab tab : tabs) {
            if (tab.shouldDisplay()) list.add(tab);
        }
        cachedTabs = list;
        cachedLevel = level;
        return cachedTabs;
    }

    private boolean readTabHover(Minecraft client, CreativeModeInventoryScreen cs) {
        List<CreativeModeTab> tabs = getCachedTabs(client);
        if (tabs == null) return false;

        double mx = client.mouseHandler.xpos() - cs.leftPos;
        double my = client.mouseHandler.ypos() - cs.topPos;

        if (my > 30 || mx < 0) return false;

        for (int i = 0, n = tabs.size(); i < n; i++) {
            CreativeModeTab tab = tabs.get(i);
            if (cs.checkTabClicked(tab, mx, my)) {
                String name = tab.getDisplayName().getString();
                if (name != currentHoveredName && !name.equals(currentHoveredName)) {
                    currentHoveredName = name;
                    if (enabled) TTSManager.speak(name);
                }
                return true;
            }
        }
        return false;
    }

    private void readSlotHover(AbstractContainerScreen<?> cs) {
        Slot hoveredSlot = cs.hoveredSlot;
        if (hoveredSlot != null && hoveredSlot.hasItem()) {
            if (hoveredSlot == lastSlot) {
                ItemStack stack = hoveredSlot.getItem();
                if (stack == lastStack) return;
                lastStack = stack;
            } else {
                lastSlot = hoveredSlot;
                lastStack = hoveredSlot.getItem();
            }

            String name = lastStack.getHoverName().getString();
            if (name != currentHoveredName && !name.equals(currentHoveredName)) {
                currentHoveredName = name;
                if (enabled) TTSManager.speak(name);
            }
        } else {
            if (!currentHoveredName.isEmpty()) {
                currentHoveredName = "";
            }
            lastSlot = null;
            lastStack = null;
        }
    }

    private static void readCrosshairTarget(Minecraft client) {
        HitResult hit = client.hitResult;
        if (hit == null) return;

        HitResult.Type type = hit.getType();
        if (type == HitResult.Type.MISS) return;

        if (type == HitResult.Type.BLOCK) {
            BlockHitResult blockHit = (BlockHitResult) hit;
            if (client.level != null) {
                BlockState state = client.level.getBlockState(blockHit.getBlockPos());
                if (!state.isAir()) {
                    ItemStack stack = state.getBlock().getCloneItemStack(
                            client.level, blockHit.getBlockPos(), state, true);
                    TTSManager.speak(stack.getHoverName().getString());
                }
            }
        } else if (type == HitResult.Type.ENTITY) {
            Entity entity = ((EntityHitResult) hit).getEntity();
            String name = entity.getDisplayName().getString();
            if (!name.isBlank()) {
                TTSManager.speak(name);
            }
        }
    }
}
