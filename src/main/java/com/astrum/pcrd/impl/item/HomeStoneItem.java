package com.astrum.pcrd.impl.item;

import com.astrum.pcrd.impl.config.ServerConfig;
import com.astrum.pcrd.impl.world.AstrumDimensions;
import com.astrum.pcrd.impl.world.HomeStoneBinding;
import com.astrum.pcrd.impl.world.TeleportChannelManager;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;

/**
 * The Guildhouse Home Stone ({@code astrum:home_stone}): right-click (aiming at air or a block) to
 * begin a stationary warmup channel back to the bound Guildhouse island.
 *
 * <p>Craft a bound Home Stone with an emerald to produce a duplicate key bound to the same island
 * without consuming the original; anyone carrying a matching key automatically gains co-living
 * build/storage access on that island.
 */
@ApiStatus.Internal
public final class HomeStoneItem extends Item {

    public static final String NAME_KEY = "item.astrum.home_stone";
    public static final String TOOLTIP_BOUND = "astrum.home_stone.tooltip.bound";
    public static final String TOOLTIP_UNBOUND = "astrum.home_stone.tooltip.unbound";
    public static final String TOOLTIP_USE = "astrum.home_stone.tooltip.use";
    public static final String TOOLTIP_CLONE = "astrum.home_stone.tooltip.clone";

    private static final int COLOR_GOLD = 0xFFAA00;
    private static final int COLOR_AQUA = 0x55FFFF;
    private static final int COLOR_GRAY = 0xAAAAAA;

    public HomeStoneItem(Properties properties) {
        super(properties);
    }

    public static Set<String> langKeys() {
        return Set.of(NAME_KEY, TOOLTIP_BOUND, TOOLTIP_UNBOUND, TOOLTIP_USE, TOOLTIP_CLONE);
    }

    /** Creates a single bound Home Stone stack for the given binding. */
    public static ItemStack createBound(HomeStoneBinding binding) {
        ItemStack stack = new ItemStack(AstrumItems.HOME_STONE.get());
        stack.set(AstrumDataComponents.HOME_BINDING.get(), binding);
        return stack;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.get(AstrumDataComponents.HOME_BINDING.get()) != null || super.isFoil(stack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            TeleportChannelManager.requestHomeStone(serverPlayer, stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            TeleportChannelManager.requestHomeStone(serverPlayer, context.getItemInHand());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(
            ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        HomeStoneBinding binding = stack.get(AstrumDataComponents.HOME_BINDING.get());
        if (binding != null) {
            String owner = binding.ownerName().isBlank() ? "#" + binding.islandId() : binding.ownerName();
            tooltip.add(Component.translatable(TOOLTIP_BOUND, binding.islandId(), owner).withColor(COLOR_GOLD));
        } else {
            tooltip.add(Component.translatable(TOOLTIP_UNBOUND).withColor(COLOR_GRAY));
        }
        int warmupTicks = ServerConfig.SPEC.isLoaded()
                ? ServerConfig.WORLD.teleportWarmupTicks.get()
                : AstrumDimensions.DEFAULT_TELEPORT_WARMUP_TICKS;
        int secs = Math.max(0, (warmupTicks + 19) / 20);
        tooltip.add(Component.translatable(TOOLTIP_USE, secs).withColor(COLOR_AQUA));
        tooltip.add(Component.translatable(TOOLTIP_CLONE).withColor(COLOR_GRAY));
    }
}
