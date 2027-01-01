package com.example.statbook;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.chat.numbers.FixedFormat;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ScoreAccess;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Mod("statbook")
public class StatBookMod {
    private static final String OWNER = "statbook_owner";
    private static final String OBJECTIVE = "statbook_title";
    private static final int MAX_LEVEL = 1000;

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("statbook");
    public static final DeferredItem<StatsBookItem> BOOK =
            ITEMS.register("stats_book", () -> new StatsBookItem(new Item.Properties().stacksTo(1)));

    public StatBookMod(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(this::registerPayloads);

        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                checkUnlocks(player);
                refreshTitle(player);
                syncBook(player);
            }
        });

        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                refreshTitle(player);
                syncBook(player);
            }
        });

        // Книгу нельзя выбросить: выброшенная исчезает и тут же выдаётся снова
        NeoForge.EVENT_BUS.addListener((ItemTossEvent event) -> {
            if (isStatBook(event.getEntity().getItem())) event.setCanceled(true);
        });

        // При смерти книга не выпадает
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                Inventory inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    if (isStatBook(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
                }
            }
        });

        // Раз в секунду: новые титулы и проверка, что книга ровно одна
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            if (event.getServer().getTickCount() % 20 != 0) return;
            for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
                if (!player.isAlive()) continue;
                checkUnlocks(player);
                syncBook(player);
            }
        });

        // Титул в табе
        NeoForge.EVENT_BUS.addListener((PlayerEvent.TabListNameFormat event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                Title title = equipped(player);
                if (title != null) {
                    event.setDisplayName(tag(title).append(" ")
                            .append(Component.literal(player.getGameProfile().getName())
                                    .withStyle(ChatFormatting.WHITE)));
                }
            }
        });

        NeoForge.EVENT_BUS.addListener(this::registerCommands);
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2");
        registrar.playToClient(Net.Stats.TYPE, Net.Stats.CODEC,
                (payload, context) -> ClientHandler.handle(payload));
        registrar.playToServer(Net.Equip.TYPE, Net.Equip.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) equip(player, payload.id());
        });
    }

    public static void sendStats(ServerPlayer player, boolean open) {
        int size = 0;
        for (Title title : Title.values()) size += title.needs.size();
        int[] kills = new int[size];
        int i = 0;
        for (Title title : Title.values()) {
            for (Title.Need need : title.needs) kills[i++] = Title.kills(player, need.mob());
        }
        int level = level(player);
        PacketDistributor.sendToPlayer(player, new Net.Stats(open, player.getGameProfile().getName(),
                level, xp(player), xpNeeded(level), data(player).getString("statbook_title"), kills));
    }

    private void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("stats")
                .then(Commands.literal("add").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("xp")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 1_000_000))
                                                .executes(ctx -> addXp(ctx.getSource(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        IntegerArgumentType.getInteger(ctx, "amount")))))))
                .then(Commands.literal("set").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("lvl")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("level", IntegerArgumentType.integer(1, MAX_LEVEL))
                                                .executes(ctx -> setLevel(ctx.getSource(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        IntegerArgumentType.getInteger(ctx, "level"))))))));
    }

    // ---------- Уровень ----------

    // Данные из PlayerPersisted сохраняются после смерти и перезахода
    private static CompoundTag data(ServerPlayer player) {
        CompoundTag root = player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) root.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return root.getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static int level(ServerPlayer player) {
        return Math.max(1, data(player).getInt("statbook_level"));
    }

    private static int xp(ServerPlayer player) {
        return data(player).getInt("statbook_xp");
    }

    private static int xpNeeded(int level) {
        return level * 20;
    }

    private static int addXp(CommandSourceStack source, ServerPlayer player, int amount) {
        int oldLevel = level(player);
        int level = oldLevel;
        int xp = xp(player) + amount;
        while (level < MAX_LEVEL && xp >= xpNeeded(level)) {
            xp -= xpNeeded(level);
            level++;
        }
        if (level >= MAX_LEVEL) xp = 0;
        data(player).putInt("statbook_level", level);
        data(player).putInt("statbook_xp", xp);
        if (level > oldLevel) {
            player.sendSystemMessage(Component.literal("Новый уровень: " + level).withStyle(ChatFormatting.GREEN));
        }
        sendStats(player, false);
        source.sendSuccess(() -> Component.literal(player.getGameProfile().getName() + ": +" + amount + " XP"), true);
        return 1;
    }

    private static int setLevel(CommandSourceStack source, ServerPlayer player, int level) {
        data(player).putInt("statbook_level", level);
        data(player).putInt("statbook_xp", 0);
        sendStats(player, false);
        source.sendSuccess(() -> Component.literal(player.getGameProfile().getName() + ": уровень " + level), true);
        return 1;
    }

    // ---------- Титулы ----------

    private static MutableComponent tag(Title title) {
        return Component.literal("[" + title.label + "]").withStyle(title.color);
    }

    private static Title equipped(ServerPlayer player) {
        return Title.byId(data(player).getString("statbook_title"));
    }

    private static int equip(ServerPlayer player, String id) {
        if (id.equals("none")) {
            data(player).remove("statbook_title");
        } else {
            Title title = Title.byId(id);
            if (title == null || !title.unlocked(player)) {
                player.sendSystemMessage(Component.literal("Этот титул не открыт").withStyle(ChatFormatting.RED));
                return 0;
            }
            data(player).putString("statbook_title", id);
        }
        refreshTitle(player);
        sendStats(player, false);
        player.sendSystemMessage(Component.literal("Титул обновлён"));
        return 1;
    }

    private static void checkUnlocks(ServerPlayer player) {
        for (Title title : Title.values()) {
            String key = "statbook_seen_" + title.id;
            if (!data(player).getBoolean(key) && title.unlocked(player)) {
                data(player).putBoolean(key, true);
                player.sendSystemMessage(Component.literal("Открыт титул ").append(tag(title)));
            }
        }
    }

    private static void refreshTitle(ServerPlayer player) {
        player.refreshTabListName();

        MinecraftServer server = player.getServer();
        Scoreboard board = server.getScoreboard();
        Objective objective = board.getObjective(OBJECTIVE);
        if (objective == null) {
            objective = board.addObjective(OBJECTIVE, ObjectiveCriteria.DUMMY, Component.empty(),
                    ObjectiveCriteria.RenderType.INTEGER, false, BlankFormat.INSTANCE);
        }
        board.setDisplayObjective(DisplaySlot.BELOW_NAME, objective);

        Title title = equipped(player);
        ScoreAccess score = board.getOrCreatePlayerScore(player, objective);
        score.set(0);
        score.numberFormatOverride(new FixedFormat(title == null ? Component.empty() : tag(title)));
    }

    // ---------- Книга ----------

    // Старые письменные книги из прошлой версии тоже считаются и заменяются
    private static boolean isStatBook(ItemStack stack) {
        if (!stack.is(BOOK.get()) && !stack.is(Items.WRITTEN_BOOK)) return false;
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        return custom != null && custom.copyTag().hasUUID(OWNER);
    }

    private static boolean isOwnBook(ItemStack stack, ServerPlayer player) {
        return stack.is(BOOK.get()) && isStatBook(stack)
                && stack.get(DataComponents.CUSTOM_DATA).copyTag().getUUID(OWNER).equals(player.getUUID());
    }

    // Оставляет в инвентаре ровно одну свою книгу
    private static void syncBook(ServerPlayer player) {
        Inventory inv = player.getInventory();
        boolean found = isOwnBook(player.containerMenu.getCarried(), player);

        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!isStatBook(stack)) continue;
            if (!found && isOwnBook(stack, player)) {
                found = true;
            } else {
                inv.setItem(i, ItemStack.EMPTY);
            }
        }

        if (!found) {
            ItemStack book = new ItemStack(BOOK.get());
            CompoundTag owner = new CompoundTag();
            owner.putUUID(OWNER, player.getUUID());
            book.set(DataComponents.CUSTOM_DATA, CustomData.of(owner));
            book.set(DataComponents.ITEM_NAME, Component.literal(player.getGameProfile().getName() + " Статы"));
            inv.add(book); // если инвентарь полон, попробуем через секунду
        }
    }
}
