package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.impl.InternalIds;
import com.astrum.pcrd.impl.item.AstrumItems;
import com.astrum.pcrd.impl.weapon.WeaponResonance;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Dynamic per-character item model dispatcher for {@code astrum:character_weapon}.
 *
 * <p>Scans every {@code assets/<ns>/models/item/weapon/<id>.json} at model bake time (zero hardcoded
 * character list in Java) and routes each {@code astrum:character_weapon} stack to its character's
 * standalone model based on {@code astrum:character_id}. Resource packs overriding
 * {@code assets/astrum/textures/item/weapon/<id>.png} take effect automatically on F3+T reload.
 */
@ApiStatus.Internal
@OnlyIn(Dist.CLIENT)
public final class CharacterWeaponModel {

    private static final String MODEL_DIR = "models/item/weapon";
    private static final String PREFIX = "models/";
    private static final String SUFFIX = ".json";

    private CharacterWeaponModel() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(ModelEvent.RegisterAdditional.class, CharacterWeaponModel::onRegisterAdditional);
        modBus.addListener(ModelEvent.ModifyBakingResult.class, CharacterWeaponModel::onModifyBakingResult);
    }

    private static void onRegisterAdditional(ModelEvent.RegisterAdditional event) {
        ResourceManager rm = Minecraft.getInstance().getResourceManager();
        Map<ResourceLocation, ?> found = rm.listResources(MODEL_DIR, path -> path.getPath().endsWith(SUFFIX));
        int count = 0;
        for (ResourceLocation res : found.keySet()) {
            String p = res.getPath();
            if (!p.startsWith(PREFIX) || !p.endsWith(SUFFIX)) {
                continue;
            }
            String modelPath = p.substring(PREFIX.length(), p.length() - SUFFIX.length());
            ResourceLocation modelId = ResourceLocation.fromNamespaceAndPath(res.getNamespace(), modelPath);
            event.register(ModelResourceLocation.standalone(modelId));
            count++;
        }
        Astrum.LOGGER.info("astrum: registered {} character weapon standalone model(s)", count);
    }

    private static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        ModelResourceLocation baseKey = ModelResourceLocation.inventory(
                InternalIds.id(AstrumItems.WEAPON_PATH));
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        BakedModel base = models.get(baseKey);
        if (base == null) {
            Astrum.LOGGER.warn("astrum: base model {} not found during ModifyBakingResult", baseKey);
            return;
        }
        models.put(baseKey, new DispatchBakedModel(base, models));
    }

    private static final class DispatchBakedModel extends BakedModelWrapper<BakedModel> {

        private final ItemOverrides overrides;

        DispatchBakedModel(BakedModel original, Map<ModelResourceLocation, BakedModel> allModels) {
            super(original);
            this.overrides = new ItemOverrides() {
                @Override
                public @Nullable BakedModel resolve(BakedModel model, ItemStack stack,
                        @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed) {
                    Optional<ResourceLocation> charId = WeaponResonance.heldCharacterId(stack);
                    if (charId.isPresent()) {
                        ResourceLocation id = charId.get();
                        ResourceLocation sub = ResourceLocation.fromNamespaceAndPath(
                                id.getNamespace(), "item/weapon/" + id.getPath());
                        BakedModel custom = allModels.get(ModelResourceLocation.standalone(sub));
                        if (custom != null) {
                            return custom;
                        }
                    }
                    return original.getOverrides().resolve(original, stack, level, entity, seed);
                }
            };
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }
}
