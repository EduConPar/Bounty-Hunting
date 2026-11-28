package com.bounty.compat;

import com.bounty.BountyMod;
import java.lang.reflect.Method;
import java.util.UUID;
import net.neoforged.fml.ModList;

/**
 * La protección de personaje nuevo de personajes: a quien la tiene no se le puede poner precio.
 *
 * <p>Por reflexión, sin depender del jar: bounty funciona igual sin personajes, solo que entonces
 * nadie está protegido.
 */
public final class PersonajesCompat {
   private static final Method IS_PROTECTED = find();

   private PersonajesCompat() {
   }

   private static Method find() {
      if (!ModList.get().isLoaded("personajes")) {
         return null;
      }

      try {
         return Class.forName("com.personajes.api.PersonajesApi").getMethod("isProtected", UUID.class);
      } catch (ReflectiveOperationException | LinkageError e) {
         BountyMod.LOGGER.error("personajes está instalado pero no trae PersonajesApi.isProtected: la protección no frenará órdenes", e);
         return null;
      }
   }

   /** Si el personaje con el que juega (o jugó por última vez) tiene la protección contra jugadores. */
   public static boolean isProtected(UUID player) {
      if (IS_PROTECTED == null) {
         return false;
      }

      try {
         return (Boolean)IS_PROTECTED.invoke(null, player);
      } catch (ReflectiveOperationException | RuntimeException e) {
         BountyMod.LOGGER.error("Falló la consulta de protección de {}", player, e);
         return false;
      }
   }
}
