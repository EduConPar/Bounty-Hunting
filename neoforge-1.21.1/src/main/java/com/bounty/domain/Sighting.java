package com.bounty.domain;

/**
 * Un avistamiento del buscado: qué lo delató, dónde y cuándo.
 *
 * <p>Se guardan las dos fechas porque la crónica se lee en el chat con la del calendario del
 * servidor y la real entre paréntesis. {@code serverDate} es null si SkipNight no está instalado.
 */
public class Sighting {
   public String reason;
   public String dimension;
   public int x;
   public int y;
   public int z;
   public long at;
   public String serverDate;
   /** Quién le delató, cuando se sabe. Null en los avistamientos que no tienen un culpable concreto. */
   public String detail;

   public Sighting() {
   }

   public Sighting(SightingReason reason, String dimension, int x, int y, int z, long at, String serverDate, String detail) {
      this.reason = reason.id();
      this.dimension = dimension;
      this.x = x;
      this.y = y;
      this.z = z;
      this.at = at;
      this.serverDate = serverDate;
      this.detail = detail;
   }

   public SightingReason reason() {
      return SightingReason.byId(this.reason);
   }
}
