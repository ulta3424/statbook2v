package com.example.statbook;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class BookScreen extends Screen {
    private static final ResourceLocation BACKGROUND =
            ResourceLocation.fromNamespaceAndPath("statbook", "textures/gui/book.png");
    private static final int W = 192, H = 220;
    private static final int INK = 0xFF3A2410, GOLD = 0xFFD4A546, DARK = 0xFF2A170C;

    private Net.Stats data;
    private boolean titlesOpen;
    private float shown; // плавное заполнение кольца
    private int left, top;

    public BookScreen(Net.Stats data) {
        super(Component.literal("Статы"));
        this.data = data;
    }

    public void setData(Net.Stats data) {
        this.data = data;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partialTick) {
        super.renderBackground(g, mx, my, partialTick);
        g.blit(BACKGROUND, left, top, 0, 0, W, H, 256, 256);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        super.render(g, mx, my, partialTick);
        if (titlesOpen) renderTitles(g, mx, my);
        else renderMain(g, mx, my);
    }

    private void center(GuiGraphics g, String text, int y, int color) {
        g.drawString(font, text, left + (W - font.width(text)) / 2, top + y, color, false);
    }

    private void plate(GuiGraphics g, int x, int y, int w, int h, boolean hover) {
        g.fill(left + x, top + y, left + x + w, top + y + h, hover ? 0xFFFFE08A : GOLD);
        g.fill(left + x + 1, top + y + 1, left + x + w - 1, top + y + h - 1, DARK);
        g.fill(left + x + 3, top + y + 3, left + x + w - 3, top + y + h - 3, hover ? 0xFF5A3620 : 0xFF40261A);
    }

    private boolean over(double mx, double my, int x, int y, int w, int h) {
        return mx >= left + x && mx < left + x + w && my >= top + y && my < top + y + h;
    }

    private void renderMain(GuiGraphics g, int mx, int my) {
        center(g, data.name() + " Статы", 12, INK);

        float target = data.need() > 0 ? (float) data.xp() / data.need() : 0;
        shown += (target - shown) * 0.08f;
        drawRing(g, left + W / 2, top + 84, shown);

        g.pose().pushPose();
        g.pose().translate(left + W / 2f, top + 80, 0);
        g.pose().scale(2.5f, 2.5f, 1);
        String level = String.valueOf(data.level());
        g.drawString(font, level, -font.width(level) / 2, -4, 0xFFFFE08A, true);
        g.pose().popPose();
        g.drawCenteredString(font, "ЛВЛ", left + W / 2, top + 96, 0xFFC8B088);

        center(g, "Опыт: " + data.xp() + " / " + data.need(), 133, INK);

        Title title = Title.byId(data.title());
        plate(g, 36, 152, 120, 24, over(mx, my, 36, 152, 120, 24));
        Component label = title == null
                ? Component.literal("Без титула").withStyle(ChatFormatting.GRAY)
                : Component.literal(title.label).withStyle(title.color);
        g.drawCenteredString(font, label, left + W / 2, top + 160, 0xFFFFFFFF);
        center(g, "Нажми, чтобы выбрать титул", 186, 0xFF7A5A35);
    }

    private void drawRing(GuiGraphics g, int cx, int cy, float progress) {
        int outer = 40;
        for (int y = -outer; y <= outer; y++) {
            for (int x = -outer; x <= outer; x++) {
                double r = Math.sqrt(x * x + y * y);
                if (r > outer) continue;
                int color;
                if (r > 38) color = GOLD;
                else if (r > 31) {
                    // угол от верхней точки по часовой стрелке, от 0 до 1
                    double angle = Math.atan2(x, -y) / (Math.PI * 2);
                    if (angle < 0) angle += 1;
                    if (angle <= progress) color = r > 35 ? 0xFF5FD4F0 : 0xFF2A8FC0;
                    else color = DARK;
                } else if (r > 29) color = GOLD;
                else color = 0xFF40261A;
                g.fill(cx + x, cy + y, cx + x + 1, cy + y + 1, color);
            }
        }
    }

    private boolean unlocked(Title title) {
        int i = offset(title);
        for (Title.Need need : title.needs) {
            if (data.kills()[i++] < need.count()) return false;
        }
        return true;
    }

    private int offset(Title title) {
        int i = 0;
        for (Title t : Title.values()) {
            if (t == title) break;
            i += t.needs.size();
        }
        return i;
    }

    private void renderTitles(GuiGraphics g, int mx, int my) {
        center(g, "Титулы", 12, INK);
        List<Component> tooltip = null;
        int y = 34;
        for (Title title : Title.values()) {
            boolean hover = over(mx, my, 20, y, 152, 16);
            boolean open = unlocked(title);
            plate(g, 20, y, 152, 16, hover);
            Component name = Component.literal(title.label)
                    .withStyle(open ? title.color : ChatFormatting.DARK_GRAY);
            g.drawString(font, name, left + 27, top + y + 4, 0xFFFFFFFF, false);
            String mark = title.id.equals(data.title()) ? "✔" : open ? "" : "✖";
            g.drawString(font, mark, left + 158, top + y + 4, open ? 0xFF7CFC7C : 0xFF9A5A50, false);

            if (hover) {
                tooltip = new ArrayList<>();
                tooltip.add(Component.literal(title.label).withStyle(title.color));
                tooltip.add(Component.literal("Нужно убить:").withStyle(ChatFormatting.GRAY));
                int i = offset(title);
                for (Title.Need need : title.needs) {
                    int kills = Math.min(data.kills()[i++], need.count());
                    tooltip.add(need.mob().getDescription().copy()
                            .append(": " + kills + " / " + need.count())
                            .withStyle(kills >= need.count() ? ChatFormatting.GREEN : ChatFormatting.WHITE));
                }
                tooltip.add(open
                        ? Component.literal("Нажми, чтобы надеть").withStyle(ChatFormatting.YELLOW)
                        : Component.literal("Закрыт").withStyle(ChatFormatting.RED));
            }
            y += 17;
        }
        plate(g, 20, 192, 72, 16, over(mx, my, 20, 192, 72, 16));
        g.drawCenteredString(font, "Назад", left + 56, top + 196, 0xFFE8D4A8);
        plate(g, 100, 192, 72, 16, over(mx, my, 100, 192, 72, 16));
        g.drawCenteredString(font, "Снять", left + 136, top + 196, 0xFFE8D4A8);
        if (tooltip != null) g.renderComponentTooltip(font, tooltip, mx, my);
    }

    private void click() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0f));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        if (!titlesOpen) {
            if (over(mx, my, 36, 152, 120, 24)) {
                titlesOpen = true;
                click();
                return true;
            }
        } else {
            int y = 34;
            for (Title title : Title.values()) {
                if (over(mx, my, 20, y, 152, 16) && unlocked(title)) {
                    PacketDistributor.sendToServer(new Net.Equip(title.id));
                    titlesOpen = false;
                    click();
                    return true;
                }
                y += 17;
            }
            if (over(mx, my, 100, 192, 72, 16)) {
                PacketDistributor.sendToServer(new Net.Equip("none"));
                titlesOpen = false;
                click();
                return true;
            }
            if (over(mx, my, 20, 192, 72, 16)) {
                titlesOpen = false;
                click();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }
}
