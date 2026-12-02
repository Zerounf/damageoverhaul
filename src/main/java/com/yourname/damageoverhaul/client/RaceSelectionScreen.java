package com.yourname.damageoverhaul.client;

import com.yourname.damageoverhaul.registry.ModMessages;
import com.yourname.damageoverhaul.registry.ModMessages.RaceSyncPacket.RaceSummary;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 种族选择界面（首次进入世界无种族时自动弹出）。
 * 左列种族列表（滚轮翻页），右区详情（描述/抗性/韧性/空手分布/初始属性等级），
 * 底部确认按钮提交选择包（服务端校验后分配并回推同步）。
 */
public class RaceSelectionScreen extends Screen {

    private static final int PANEL_W = 340;
    private static final int PANEL_H = 214;
    private static final int LIST_W = 130;
    private static final int HEADER_H = 24;
    private static final int ROW_H = 18;
    private static final int VISIBLE_ROWS = 9;

    private static final int COLOR_PANEL_BG = 0xF0101014;
    private static final int COLOR_PANEL_BORDER = 0xFF4A4A55;
    private static final int COLOR_TITLE = 0xFFFFFFFF;
    private static final int COLOR_ROW = 0xFFE8E8F0;
    private static final int COLOR_ROW_HOVER = 0xFF9AA0FF;
    private static final int COLOR_ROW_SELECTED = 0xFF80FF20;
    private static final int COLOR_ROW_BG_HOVER = 0x30282F45;
    private static final int COLOR_ROW_BG_SELECTED = 0x30204818;
    private static final int COLOR_SECTION = 0xFFB0B0C0;
    private static final int COLOR_VALUE = 0xFFE8E8F0;

    private int left;
    private int top;
    private int selected = -1;
    private int scrollOffset = 0;
    private Button confirmButton;

    public RaceSelectionScreen() {
        super(Component.translatable("screen.damageoverhaul.race_title"));
    }

    @Override
    protected void init() {
        this.left = (this.width - PANEL_W) / 2;
        this.top = (this.height - PANEL_H) / 2;

        // 预选当前种族
        List<RaceSummary> races = RaceClientState.getRaces();
        String ownId = RaceClientState.getOwnRaceId();
        for (int i = 0; i < races.size(); i++) {
            if (races.get(i).id.equals(ownId)) {
                selected = i;
                break;
            }
        }

        confirmButton = Button.builder(Component.translatable("screen.damageoverhaul.race_confirm"),
                        b -> confirmSelection())
                .bounds(left + PANEL_W - 92, top + PANEL_H - 24, 82, 18)
                .build();
        addRenderableWidget(confirmButton);
    }

    private void confirmSelection() {
        List<RaceSummary> races = RaceClientState.getRaces();
        if (selected < 0 || selected >= races.size()) return;
        ModMessages.CHANNEL.sendToServer(new ModMessages.RaceSelectPacket(races.get(selected).id));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);

        g.fill(left, top, left + PANEL_W, top + PANEL_H, COLOR_PANEL_BG);
        g.fill(left, top, left + PANEL_W, top + 1, COLOR_PANEL_BORDER);
        g.fill(left, top + PANEL_H - 1, left + PANEL_W, top + PANEL_H, COLOR_PANEL_BORDER);
        g.fill(left, top, left + 1, top + PANEL_H, COLOR_PANEL_BORDER);
        g.fill(left + PANEL_W - 1, top, left + PANEL_W, top + PANEL_H, COLOR_PANEL_BORDER);

        g.drawCenteredString(this.font, this.title, left + PANEL_W / 2, top + 8, COLOR_TITLE);

        List<RaceSummary> races = RaceClientState.getRaces();
        int listTop = top + HEADER_H;
        int listBottom = top + PANEL_H - 28;
        int rowsTop = listTop + 4;

        // ===== 左列：种族列表 =====
        if (selected >= races.size()) selected = races.isEmpty() ? -1 : 0;
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            int index = scrollOffset + row;
            if (index >= races.size()) break;
            int y = rowsTop + row * ROW_H;
            boolean hover = mouseX >= left + 8 && mouseX < left + 8 + LIST_W
                    && mouseY >= y && mouseY < y + ROW_H - 2;
            if (index == selected) {
                g.fill(left + 8, y, left + 8 + LIST_W, y + ROW_H - 2, COLOR_ROW_BG_SELECTED);
            } else if (hover) {
                g.fill(left + 8, y, left + 8 + LIST_W, y + ROW_H - 2, COLOR_ROW_BG_HOVER);
            }
            int color = index == selected ? COLOR_ROW_SELECTED : (hover ? COLOR_ROW_HOVER : COLOR_ROW);
            RaceSummary r = races.get(index);
            String text = RaceClientState.displayName(r).getString();
            g.drawString(this.font, text, left + 12, y + 4, color, false);
            if (r.id.equals(RaceClientState.getOwnRaceId())) {
                g.drawString(this.font, "●", left + 8 + LIST_W - 10, y + 4, COLOR_ROW_SELECTED, false);
            }
        }
        if (races.size() > VISIBLE_ROWS) {
            String page = (scrollOffset + 1) + "-" + Math.min(races.size(), scrollOffset + VISIBLE_ROWS)
                    + "/" + races.size();
            g.drawString(this.font, page, left + 8, listBottom - 8, COLOR_SECTION, false);
        }

        // ===== 分隔线 =====
        int dividerX = left + 8 + LIST_W + 6;
        g.fill(dividerX, listTop, dividerX + 1, listBottom, COLOR_PANEL_BORDER);

        // ===== 右区：详情 =====
        int detailX = dividerX + 8;
        int detailW = left + PANEL_W - 10 - detailX;
        int y = listTop + 2;
        if (selected >= 0 && selected < races.size()) {
            RaceSummary r = races.get(selected);

            g.drawString(this.font, RaceClientState.displayName(r).withStyle(ChatFormatting.YELLOW),
                    detailX, y, COLOR_VALUE, false);
            y += 12;

            for (var line : this.font.split(RaceClientState.displayDescription(r), detailW)) {
                g.drawString(this.font, line, detailX, y, COLOR_SECTION, false);
                y += 10;
            }
            y += 4;

            // 类型抗性
            if (!r.resistances.isEmpty()) {
                g.drawString(this.font, Component.translatable("screen.damageoverhaul.race_resistances")
                        .withStyle(ChatFormatting.AQUA), detailX, y, COLOR_SECTION, false);
                y += 10;
                for (var e : r.resistances.entrySet()) {
                    String line = "  " + e.getKey() + ": " + formatSigned(e.getValue()) + "%";
                    g.drawString(this.font, line, detailX, y, COLOR_VALUE, false);
                    y += 10;
                    if (y > listBottom - 30) break;
                }
            }

            // 基础韧性
            if (r.baseToughness != 0) {
                g.drawString(this.font, Component.translatable("screen.damageoverhaul.race_toughness",
                        formatSigned(r.baseToughness)), detailX, y, COLOR_SECTION, false);
                y += 10;
            }

            // 空手分布
            if (r.unarmedDistribution != null && !r.unarmedDistribution.isEmpty()) {
                g.drawString(this.font, Component.translatable("screen.damageoverhaul.race_unarmed")
                        .withStyle(ChatFormatting.AQUA), detailX, y, COLOR_SECTION, false);
                y += 10;
                StringBuilder sb = new StringBuilder("  ");
                for (var e : r.unarmedDistribution.entrySet()) {
                    if (sb.length() > 2) sb.append(", ");
                    sb.append(e.getKey()).append(" ").append(String.format("%.0f%%", e.getValue() * 100));
                }
                for (var line : this.font.split(Component.literal(sb.toString()), detailW)) {
                    g.drawString(this.font, line, detailX, y, COLOR_VALUE, false);
                    y += 10;
                    if (y > listBottom - 30) break;
                }
            }

            // 内部属性初始等级
            if (!r.internalAttributeLevels.isEmpty()) {
                g.drawString(this.font, Component.translatable("screen.damageoverhaul.race_attrs")
                        .withStyle(ChatFormatting.AQUA), detailX, y, COLOR_SECTION, false);
                y += 10;
                StringBuilder sb = new StringBuilder("  ");
                for (var e : r.internalAttributeLevels.entrySet()) {
                    if (sb.length() > 2) sb.append(", ");
                    sb.append(Component.translatable("attribute.damageoverhaul." + e.getKey()).getString())
                            .append(" Lv.").append(e.getValue());
                }
                for (var line : this.font.split(Component.literal(sb.toString()), detailW)) {
                    g.drawString(this.font, line, detailX, y, COLOR_VALUE, false);
                    y += 10;
                    if (y > listBottom - 30) break;
                }
            }
        } else {
            g.drawString(this.font, Component.translatable("screen.damageoverhaul.race_none_detail"),
                    detailX, y, COLOR_SECTION, false);
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    private static String formatSigned(float v) {
        return (v >= 0 ? "+" : "") + String.format("%.0f", v);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        List<RaceSummary> races = RaceClientState.getRaces();
        int maxOffset = Math.max(0, races.size() - VISIBLE_ROWS);
        scrollOffset = Math.max(0, Math.min(maxOffset, scrollOffset - (int) Math.signum(delta)));
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        List<RaceSummary> races = RaceClientState.getRaces();
        int rowsTop = top + HEADER_H + 4;
        if (mouseX >= left + 8 && mouseX < left + 8 + LIST_W) {
            int row = (int) ((mouseY - rowsTop) / ROW_H);
            int index = scrollOffset + row;
            if (row >= 0 && index >= 0 && index < races.size()
                    && mouseY >= rowsTop && mouseY < top + PANEL_H - 28) {
                selected = index;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }
}
