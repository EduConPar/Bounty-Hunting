package com.bounty.compat;

import com.bounty.BountyMod;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import java.lang.reflect.Method;
import java.util.UUID;
import net.neoforged.fml.ModList;

/**
 * De dónde sale la cara de un buscado.
 *
 * <p>Una cabeza no lleva la piel dentro: lleva un perfil, y el juego resuelve la textura a partir de
 * él. Con un jugador conectado basta con copiar su perfil, que ya viene con la piel puesta. Con uno
 * desconectado no hay perfil que copiar, y el juego solo sabe preguntárselo a Mojang — que no conoce
 * ni las pieles personalizadas ni, en un servidor sin autenticación, los propios UUID. De ahí que las
 * cabezas de los ausentes salieran en blanco.
 *
 * <p>SkinRestorer guarda esas pieles y sabe devolverlas por UUID aunque el dueño lleve meses sin
 * entrar. Se le pregunta por reflexión para no atarse a él: sin SkinRestorer todo sigue funcionando,
 * simplemente se vuelve a depender de Mojang.
 */
public final class SkinCompat {
   private static final boolean LOADED = ModList.get().isLoaded("skinrestorer");
   private static final Method GET_STORAGE = resolve("net.lionarius.skinrestorer.SkinRestorer", "getSkinStorage");
   private static final Method HAS_SKIN = resolveStorageMethod("hasSavedSkin");
   private static final Method GET_SKIN = resolveStorageMethod("getSkin");
   private static final Method SKIN_VALUE = resolve("net.lionarius.skinrestorer.skin.SkinValue", "value");

   /** Lo que el juego acepta como nombre de jugador. */
   private static final java.util.regex.Pattern VALID_NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,16}");

   private SkinCompat() {
   }

   public static boolean available() {
      return LOADED && GET_STORAGE != null && HAS_SKIN != null && GET_SKIN != null && SKIN_VALUE != null;
   }

   private static Method resolve(String className, String method) {
      try {
         return Class.forName(className).getMethod(method);
      } catch (ClassNotFoundException | NoSuchMethodException | LinkageError ignored) {
         return null;
      }
   }

   private static Method resolveStorageMethod(String name) {
      try {
         return Class.forName("net.lionarius.skinrestorer.skin.SkinStorage").getMethod(name, UUID.class);
      } catch (ClassNotFoundException | NoSuchMethodException | LinkageError ignored) {
         return null;
      }
   }

   /**
    * La piel guardada de un jugador, esté o no conectado.
    *
    * @return la propiedad de texturas, o null si no hay nada guardado.
    */
   public static Property savedSkin(UUID player) {
      if (!available()) {
         return null;
      }

      try {
         Object storage = GET_STORAGE.invoke(null);
         if (storage == null) {
            return null;
         }

         // Hay que preguntar primero. Pedirle la piel de alguien que no tiene ninguna guardada hace
         // que SkinRestorer reviente por dentro al leer un fichero que no existe, y ese error subía
         // hasta el tablón y lo dejaba sin abrir.
         if (!Boolean.TRUE.equals(HAS_SKIN.invoke(storage, player))) {
            return null;
         }

         Object skin = GET_SKIN.invoke(storage, player);
         return skin == null ? null : (Property)SKIN_VALUE.invoke(skin);
      } catch (ReflectiveOperationException | RuntimeException e) {
         BountyMod.LOGGER.error("No se pudo leer la piel de {} en SkinRestorer", player, e);
         return null;
      }
   }

   /** Un perfil con la piel guardada puesta, listo para una cabeza. Null si no hay piel que poner. */
   public static GameProfile profileWithSavedSkin(UUID player, String name) {
      // Sin un nombre válido no se construye nada: el perfil viaja al cliente y su formato exige un
      // nombre de jugador de verdad. Con uno vacío o raro el objeto no se puede enviar y se lleva por
      // delante la pantalla entera.
      if (name == null || !VALID_NAME.matcher(name).matches()) {
         return null;
      }

      Property skin = savedSkin(player);
      if (skin == null) {
         return null;
      }

      try {
         // El perfil se construye ya con la piel dentro. Un GameProfile recién hecho trae un mapa de
         // propiedades inmutable, así que añadírsela después no es que no funcione: revienta.
         // El authlib de 1.21.1 no tiene constructor con PropertyMap: se crea el perfil y se le
         // añaden las propiedades después.
         GameProfile profile = new GameProfile(player, name);
         profile.getProperties().put("textures", skin);
         return profile;
      } catch (RuntimeException e) {
         BountyMod.LOGGER.error("No se pudo montar el perfil de {} con su piel guardada", name, e);
         return null;
      }
   }
}
