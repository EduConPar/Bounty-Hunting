package com.bounty.state;

import com.bounty.domain.Bounty;
import com.bounty.domain.Prisoner;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Guarda y carga el estado en JSON.
 *
 * <p>Se escribe primero en un temporal y se mueve encima, para que un apagón a media escritura no
 * deje el fichero a medias. Si al cargar resulta ilegible se aparta con un nombre distinto en vez de
 * sobrescribirlo: contiene recompensas de jugadores y perder eso en silencio sería peor que fallar.
 */
public final class BountyStorage {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   public static final int SCHEMA_VERSION = 1;
   private final Path file;

   public BountyStorage(Path file) {
      this.file = file;
   }

   public void load(BountyState state) throws IOException {
      if (!Files.exists(this.file)) {
         return;
      }

      String content = Files.readString(this.file, StandardCharsets.UTF_8);

      BountyStorage.StateData data;
      try {
         data = GSON.fromJson(content, BountyStorage.StateData.class);
         if (data == null) {
            throw new JsonSyntaxException("fichero de estado vacío");
         }
      } catch (IllegalStateException | JsonSyntaxException e) {
         Path backup = this.file.resolveSibling(this.file.getFileName() + ".broken-" + Instant.now().getEpochSecond());
         Files.copy(this.file, backup, StandardCopyOption.REPLACE_EXISTING);
         throw new BountyStorage.CorruptStateException(backup, e);
      }

      state.loadFrom(data.bounties == null ? List.of() : data.bounties, data.prisoners == null ? List.of() : data.prisoners, data.pendingRefunds);
   }

   public void save(BountyState state) throws IOException {
      BountyStorage.StateData data = new BountyStorage.StateData();
      data.schemaVersion = SCHEMA_VERSION;
      data.bounties = new ArrayList<>(state.bounties());
      data.prisoners = new ArrayList<>(state.legacyPrisoners());
      data.pendingRefunds = state.pendingRefunds();

      Files.createDirectories(this.file.getParent());
      Path tmp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
      Files.writeString(tmp, GSON.toJson(data), StandardCharsets.UTF_8);

      try {
         Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
         Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   private static final class StateData {
      java.util.Map<String, java.util.List<com.bounty.domain.Contribution>> pendingRefunds;
      int schemaVersion;
      List<Bounty> bounties;
      List<Prisoner> prisoners;
   }

   /** El estado en disco no se pudo leer; se ha dejado una copia en {@link #backup}. */
   public static final class CorruptStateException extends IOException {
      public final Path backup;

      CorruptStateException(Path backup, Throwable cause) {
         super("estado de bounty corrupto; copia guardada en " + backup, cause);
         this.backup = backup;
      }
   }
}
