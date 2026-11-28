package com.bounty.domain;

/**
 * Cómo se ha delatado un buscado. El orden no importa; el nombre sí, porque se guarda tal cual en el
 * historial y se traduce por su clave de idioma.
 */
public enum SightingReason {
   TNT_LIT("tnt", false),
   SEEN_BY_PLAYER("player", false),
   SEEN_BY_VILLAGER("villager", false),
   ENTERED_CLAIM("claim", false),
   END_CRYSTAL_EXPLODED("end_crystal", false),
   END_PORTAL_LIT("end_portal", true),
   BOSS_SUMMONED("boss", true),
   BED_EXPLODED("bed", true),
   ANCHOR_EXPLODED("anchor", true),
   DIED("death", true),
   KILLED_PLAYER("kill", true);

   private final String id;
   private final boolean repeats;

   SightingReason(String id, boolean repeats) {
      this.id = id;
      this.repeats = repeats;
   }

   /**
    * Si vuelve a anunciarse cada vez que ocurre, aunque ya haya saltado durante esta marca.
    *
    * <p>La diferencia está entre lo que <em>pasa</em> y lo que <em>se hace</em>. Que te vean o que
    * pises un territorio es un estado: se repite solo mientras sigas ahí, y anunciarlo cada segundo
    * llenaría el chat. Matar a alguien es un hecho, y cada muerte es noticia aparte: silenciar la
    * segunda dejaba al cazador sin saber que su presa seguía cobrándose víctimas.
    */
   public boolean repeats() {
      return this.repeats;
   }

   public String id() {
      return this.id;
   }

   public String translationKey() {
      return "bounty.sighting." + this.id;
   }

   public static SightingReason byId(String id) {
      for (SightingReason reason : values()) {
         if (reason.id.equals(id)) {
            return reason;
         }
      }

      return null;
   }
}
