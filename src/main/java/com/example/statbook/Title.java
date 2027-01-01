package com.example.statbook;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;

import java.util.List;

public enum Title {
    HUNTER("hunter", "Охотник", ChatFormatting.GREEN,
            need(EntityType.ZOMBIE, 70), need(EntityType.SKELETON, 70)),
    SPIDER("spider", "Паукобой", ChatFormatting.AQUA,
            need(EntityType.SPIDER, 80)),
    SAPPER("sapper", "Сапёр", ChatFormatting.DARK_GREEN,
            need(EntityType.CREEPER, 75)),
    BUTCHER("butcher", "Мясник", ChatFormatting.RED,
            need(EntityType.COW, 80), need(EntityType.PIG, 80)),
    WITCHER("witcher", "Ведьмак", ChatFormatting.DARK_PURPLE,
            need(EntityType.WITCH, 60)),
    ENDER("ender", "Странник Края", ChatFormatting.LIGHT_PURPLE,
            need(EntityType.ENDERMAN, 80)),
    NETHER("nether", "Гроза Незера", ChatFormatting.GOLD,
            need(EntityType.BLAZE, 70), need(EntityType.WITHER_SKELETON, 60)),
    WITHER("wither", "Иссушитель", ChatFormatting.GRAY,
            need(EntityType.WITHER, 51)),
    DRAGON("dragon", "Драконоборец", ChatFormatting.YELLOW,
            need(EntityType.ENDER_DRAGON, 51));

    public record Need(EntityType<?> mob, int count) {}

    public final String id;
    public final String label;
    public final ChatFormatting color;
    public final List<Need> needs;

    Title(String id, String label, ChatFormatting color, Need... needs) {
        this.id = id;
        this.label = label;
        this.color = color;
        this.needs = List.of(needs);
    }

    private static Need need(EntityType<?> mob, int count) {
        return new Need(mob, count);
    }

    public static int kills(ServerPlayer player, EntityType<?> mob) {
        return player.getStats().getValue(Stats.ENTITY_KILLED.get(mob));
    }

    public boolean unlocked(ServerPlayer player) {
        return needs.stream().allMatch(n -> kills(player, n.mob()) >= n.count());
    }

    public static Title byId(String id) {
        for (Title t : values()) {
            if (t.id.equals(id)) return t;
        }
        return null;
    }
}
