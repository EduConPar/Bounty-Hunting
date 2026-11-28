package com.bounty.state;

import com.bounty.BountyMod;
import com.mojang.serialization.Dynamic;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.core.HolderLookup;

/**
 * Convierte pilas de objetos a texto y de vuelta, para poder guardar las recompensas en el JSON.
 *
 * <p>Se pasa por el códec de {@link ItemStack} en vez de anotar id y cantidad a mano porque las
 * recompensas pueden llevar encantamientos, nombre propio o cualquier otro componente, y perderlos al
 * guardar sería robarle al que puso la orden.
 */
public final class RewardItems {
   private RewardItems() {
   }

   public static String encode(ItemStack stack, HolderLookup.Provider registries) {
      RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
      Tag encoded = ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
      return encoded instanceof CompoundTag compound ? NbtUtils.structureToSnbt(compound) : "";
   }

   public static ItemStack decode(String encoded, HolderLookup.Provider registries) {
      try {
         CompoundTag nbt = NbtUtils.snbtToStructure(encoded);
         RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
         return ItemStack.CODEC.parse(new Dynamic<>(ops, nbt)).result().orElse(ItemStack.EMPTY);
      } catch (Exception e) {
         // Una recompensa ilegible no debe tumbar el menú entero ni impedir cobrar las demás.
         BountyMod.LOGGER.error("No se pudo leer una recompensa guardada; se omite", e);
         return ItemStack.EMPTY;
      }
   }

   public static List<ItemStack> decodeAll(List<com.bounty.domain.Contribution> contributions, HolderLookup.Provider registries) {
      List<ItemStack> stacks = new ArrayList<>();

      for (com.bounty.domain.Contribution entry : contributions) {
         ItemStack stack = decode(entry.item, registries);
         if (!stack.isEmpty()) {
            stacks.add(stack);
         }
      }

      return stacks;
   }
}
