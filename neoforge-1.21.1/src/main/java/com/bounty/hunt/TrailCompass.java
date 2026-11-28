package com.bounty.hunt;

import com.bounty.domain.Bounty;
import com.bounty.domain.Sighting;
import com.bounty.text.Msg;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;

/**
 * La brújula que sigue el rastro de un buscado.
 *
 * <p>Lleva grabado a quién sigue, y no solo unas coordenadas. Esa marca es lo que permite ponerla al
 * día sola cuando el buscado vuelve a dejarse ver: una brújula que apunta a un rastro de hace media
 * hora no sirve de nada, y obligar al cazador a volver al tablón cada vez rompía la persecución.
 */
public final class TrailCompass {
   private static final String BOUNTY_KEY = "bounty_trail";

   private TrailCompass() {
   }

   public static ItemStack create(Bounty bounty, Sighting sighting) {
      ItemStack compass = new ItemStack(Items.COMPASS);
      CompoundTag nbt = new CompoundTag();
      nbt.putString(BOUNTY_KEY, bounty.id);
      compass.set(DataComponents.CUSTOM_DATA, CustomData.of(nbt));
      compass.set(
         DataComponents.CUSTOM_NAME,
         Component.literal(Msg.raw("bounty.compass.name", bounty.targetName)).withStyle(ChatFormatting.RED).withStyle(s -> s.withItalic(false))
      );
      aim(compass, sighting);
      return compass;
   }

   /** Reapunta una brújula ya hecha al avistamiento dado. */
   public static void aim(ItemStack compass, Sighting sighting) {
      compass.set(
         DataComponents.LODESTONE_TRACKER,
         new LodestoneTracker(Optional.of(new GlobalPos(dimensionKey(sighting.dimension), new BlockPos(sighting.x, sighting.y, sighting.z))), false)
      );
      compass.set(
         DataComponents.LORE,
         new ItemLore(
            List.of(
               Msg.gray("bounty.compass.lore", String.valueOf(sighting.x), String.valueOf(sighting.y), String.valueOf(sighting.z))
                  .copy()
                  .withStyle(s -> s.withItalic(false))
            )
         )
      );
   }

   /** El id de la orden que sigue esta brújula, o null si no es una brújula de rastro. */
   public static String bountyOf(ItemStack stack) {
      if (!stack.is(Items.COMPASS)) {
         return null;
      }

      CustomData data = stack.get(DataComponents.CUSTOM_DATA);
      if (data == null) {
         return null;
      }

      String id = data.copyTag().getString(BOUNTY_KEY);
      return id.isEmpty() ? null : id;
   }

   public static boolean is(ItemStack stack) {
      return bountyOf(stack) != null;
   }

   private static ResourceKey<Level> dimensionKey(String id) {
      ResourceLocation identifier = ResourceLocation.tryParse(id == null ? "" : id);
      return identifier == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, identifier);
   }
}
