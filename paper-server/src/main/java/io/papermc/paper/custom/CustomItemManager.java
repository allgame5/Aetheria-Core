package io.papermc.paper.custom;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Central registry for modular custom items implemented directly in the server core.
 *
 * <p>Custom items are fingerprinted in-world via a sentinel value stored in the vanilla
 * {@code minecraft:custom_data} component ({@value #AETHERIA_ID}), so they never interfere
 * with plugin-provided items or the underlying base material.</p>
 */
public final class CustomItemManager {

    /** Sentinel used to fingerprint custom items inside {@code custom_data}. */
    private static final String AETHERIA_ID = "aetheria:id";

    private static final Map<String, CustomItem> REGISTRY = new ConcurrentHashMap<>();
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);

    private CustomItemManager() {
    }

    /** Registers the default set of custom items. Idempotent and thread-safe. */
    public static void init() {
        if (INITIALIZED.compareAndSet(false, true)) {
            register(CustomItem.dashBlade());
        }
    }

    public static void register(final CustomItem item) {
        REGISTRY.put(item.id(), item);
    }

    /**
     * @return a freshly created {@link ItemStack} for the given custom item id, or {@code null}.
     */
    public static @Nullable ItemStack create(final String id) {
        final CustomItem item = REGISTRY.get(id);
        return item == null ? null : item.createStack();
    }

    /**
     * Hooks item use (right-click) from {@link ItemStack#use}.
     *
     * @param stack  the stack being used
     * @param level  the server level
     * @param player the player using the item
     * @param hand   the hand used
     * @return a non-null {@link InteractionResult} if a custom item consumed the action,
     *         or {@code null} to let the vanilla logic continue
     */
    public static @Nullable InteractionResult onItemUse(
        final ItemStack stack,
        final Level level,
        final Player player,
        final InteractionHand hand
    ) {
        if (!(level instanceof ServerLevel) || stack.isEmpty()) {
            return null;
        }
        final CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) {
            return null;
        }
        final String id = customData.copyTag().getString(AETHERIA_ID).orElse("");
        final CustomItem item = REGISTRY.get(id);
        if (item == null) {
            return null;
        }
        return item.use(level, player, hand);
    }

    /** A single registered custom item definition plus its behaviour. */
    public static final class CustomItem {

        private final String id;
        private final ItemStack prototype;
        private final UseHandler handler;

        public CustomItem(final String id, final ItemStack prototype, final UseHandler handler) {
            this.id = id;
            this.prototype = prototype;
            this.handler = handler;
        }

        public String id() {
            return this.id;
        }

        public ItemStack createStack() {
            return this.prototype.copy();
        }

        public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
            return this.handler.use(level, player, hand, this.prototype.copy());
        }

        /** Builds the "Dash Blade", a custom item based on the netherite sword. */
        public static CustomItem dashBlade() {
            final ItemStack prototype = new ItemStack(Items.NETHERITE_SWORD);
            final CompoundTag tag = new CompoundTag();
            tag.putString(AETHERIA_ID, "dash_blade");
            prototype.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            prototype.set(DataComponents.CUSTOM_NAME, Component.literal("Dash Blade").withStyle(ChatFormatting.AQUA));

            return new CustomItem("dash_blade", prototype, (level, player, hand, stack) -> {
                if (player.getCooldowns().isOnCooldown(stack)) {
                    return InteractionResult.PASS;
                }

                final Vec3 look = player.getLookAngle();
                player.push(new Vec3(Math.abs(look.x) + 0.2D, 0.7D, Math.abs(look.z) + 0.2D));

                level.playSound(player, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.WIND_CHARGE_BURST, SoundSource.PLAYERS, 1.0F, 1.0F);

                if (level instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.GUST, player.getX(), player.getY() + 1.0D,
                        player.getZ(), 24, 0.3D, 0.3D, 0.3D, 0.02D);
                }

                // 3 second cooldown == 60 ticks
                player.getCooldowns().addCooldown(stack, 60);

                final Component message = Component.empty()
                    .append(Component.literal("Dash used! ").withStyle(ChatFormatting.GREEN))
                    .append(Component.literal("(3s cooldown)").withStyle(ChatFormatting.GOLD));
                player.displayClientMessage(message, true);

                return InteractionResult.SUCCESS;
            });
        }
    }

    @FunctionalInterface
    public interface UseHandler {
        InteractionResult use(Level level, Player player, InteractionHand hand, ItemStack stack);
    }
}