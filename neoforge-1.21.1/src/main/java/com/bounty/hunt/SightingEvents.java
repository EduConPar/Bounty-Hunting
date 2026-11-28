package com.bounty.hunt;

import com.bounty.domain.SightingReason;
import com.bounty.state.BountyState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Todo lo que delata a un buscado por algo que ha hecho, no por dónde está.
 *
 * <p>Se resuelve entero con eventos y sin un solo mixin, a propósito: cada gancho aquí
 * es un punto donde otro mod podría estar tocando lo mismo, y los eventos conviven bien entre sí
 * mientras que dos mixins sobre el mismo método no siempre.
 */
public final class SightingEvents {
   private SightingEvents() {
   }

   public static void register(BountyState state, BountyTicker ticker) {
      // Ninguno de los dos cancela nada: solo miran. Por eso no se toca setCanceled.
      NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, event -> {
         if (event.getLevel() instanceof ServerLevel level
            && event.getEntity() instanceof ServerPlayer serverPlayer
            && state.isWanted(serverPlayer.getUUID())) {
            onUseBlock(ticker, serverPlayer, level, event.getItemStack(), event.getPos());
         }
      });

      NeoForge.EVENT_BUS.addListener(AttackEntityEvent.class, event -> {
         if (event.getTarget() instanceof EndCrystal
            && event.getEntity() instanceof ServerPlayer serverPlayer
            && state.isWanted(serverPlayer.getUUID())) {
            ticker.sight(serverPlayer, SightingReason.END_CRYSTAL_EXPLODED);
         }
      });
   }

   private static void onUseBlock(BountyTicker ticker, ServerPlayer player, ServerLevel world, ItemStack stack, BlockPos pos) {
      var block = world.getBlockState(pos).getBlock();
      // El mechero y la bola de fuego encienden la TNT sin dejar dueño en la entidad, así que la
      // atribución tiene que salir de aquí.
      boolean igniter = stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE);

      if (igniter && block == Blocks.TNT) {
         ticker.sight(player, SightingReason.TNT_LIT);
         return;
      }

      if (block instanceof net.minecraft.world.level.block.BedBlock && world.dimension() != Level.OVERWORLD) {
         ticker.sight(player, SightingReason.BED_EXPLODED);
         return;
      }

      if (block == Blocks.RESPAWN_ANCHOR && world.dimension() != Level.NETHER) {
         // Cargarla con piedra luminosa no la revienta, y se puede cargar en cualquier dimensión.
         // Solo estalla al usarla teniendo carga y fuera del Nether, que es cuando delata.
         int charges = world.getBlockState(pos).getValue(RespawnAnchorBlock.CHARGE);
         boolean charging = stack.is(Items.GLOWSTONE) && charges < RespawnAnchorBlock.MAX_CHARGES;
         if (!charging && charges > 0) {
            ticker.sight(player, SightingReason.ANCHOR_EXPLODED);
         }

         return;
      }

      if (stack.is(Items.ENDER_EYE) && block == Blocks.END_PORTAL_FRAME) {
         // El marco lo completa vanilla después de este evento, así que hay que mirar más tarde. Y
         // más tarde de verdad: server.execute() desde el hilo del servidor corre al instante y la
         // comprobación caía antes de que el portal existiera.
         ticker.schedule(2, () -> {
            if (portalOpenedNear(world, pos)) {
               ticker.sight(player, SightingReason.END_PORTAL_LIT);
            }
         });
      }
   }

   private static boolean portalOpenedNear(ServerLevel world, BlockPos frame) {
      for (BlockPos pos : BlockPos.betweenClosed(frame.offset(-3, 0, -3), frame.offset(3, 0, 3))) {
         if (world.getBlockState(pos).is(Blocks.END_PORTAL)) {
            return true;
         }
      }

      return false;
   }

}
