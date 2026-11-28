#!/usr/bin/env bash
# Servidor de pruebas del mod bounty.
#
# Levanta un servidor con el mod puesto, mete dentro una cuadrilla de jugadores de prueba y te da op
# en cuanto entras, para que puedas probarlo todo sin preparar nada. Conéctate a "localhost".
#
#   ./test-server.sh            reutiliza el mundo de pruebas
#   ./test-server.sh --fresh    empieza con un mundo nuevo
set -u

cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/jdk/jdk-21.0.12+8}"
export PATH="$JAVA_HOME/bin:$PATH"

CREW="Ana Bob Cleo Dario Eva Fito Gala Hugo"
FIFO="$(mktemp -u /tmp/bounty-srv-XXXXXX)"
LOG="run/server-test.log"

if [ "${1:-}" = "--fresh" ]; then
  echo ">> Mundo nuevo: borrando run/world"
  rm -rf run/world
fi

mkdir -p run
echo "eula=true" > run/eula.txt

# Un servidor pensado para probar, no para jugar: sin autenticación (entras con el nombre que
# quieras), PvP encendido porque media función del mod depende de ello, y sin zona protegida en el
# spawn para poder pelearse ahí mismo.
cat > run/server.properties <<'PROPS'
online-mode=false
pvp=true
spawn-protection=0
difficulty=normal
gamemode=survival
force-gamemode=false
allow-flight=true
view-distance=8
simulation-distance=8
max-players=20
level-name=world
level-seed=bountytest
motd=Banco de pruebas de bounty
enable-command-block=true
sync-chunk-writes=false
PROPS

mkfifo "$FIFO"

# Ctrl+C tiene que darle al servidor la oportunidad de guardar el mundo y el estado del mod. Matarlo
# a secas deja las órdenes de captura como estuvieran en el último guardado automático.
shutdown() {
  echo "" 
  echo ">> Parando el servidor..."
  echo "stop" >&3 2>/dev/null
  for _ in $(seq 1 30); do
    grep -q 'All dimensions are saved' "$LOG" 2>/dev/null && break
    sleep 1
  done
  rm -f "$FIFO"
}
trap shutdown EXIT INT TERM

# Abierto en lectura y escritura a la vez, no solo escritura: abrir un fifo únicamente para escribir
# se queda bloqueado hasta que alguien lo lea, y el lector es el servidor, que todavía no ha
# arrancado. Además así el descriptor nunca se queda sin escritores, que es lo que haría que el
# servidor viera su entrada terminada y se apagase solo.
exec 3<>"$FIFO"

echo ">> Compilando..."
./gradlew build --console=plain -q || { echo "!! No compila"; exit 1; }

rm -f "$LOG"
echo ">> Arrancando el servidor. Puede tardar un minuto la primera vez."
./gradlew runServer --console=plain < "$FIFO" 2>&1 | tee "$LOG" &
SERVER_PID=$!

# Vigilante: espera a que arranque, suelta la cuadrilla, y da op a quien entre.
(
  for _ in $(seq 1 450); do grep -q 'Done (' "$LOG" 2>/dev/null && break; sleep 2; done
  if ! grep -q 'Done (' "$LOG" 2>/dev/null; then exit 0; fi

  echo "bounty admin crew 3" >&3
  sleep 2
  cat >&3 <<'BANNER'
say Banco de pruebas listo. Escribe /bounty para el tablon.
BANNER

  # Da op al primero que entre que no sea de la cuadrilla, y solo una vez a cada uno.
  opped=""
  tail -n +1 -f "$LOG" 2>/dev/null | while IFS= read -r line; do
    case "$line" in
      *" joined the game"*) ;;
      *) continue ;;
    esac
    name="${line##*(Minecraft) }"
    name="${name%% joined the game*}"
    case " $CREW " in *" $name "*) continue ;; esac
    case " $opped " in *" $name "*) continue ;; esac
    opped="$opped $name"
    sleep 1
    echo "op $name" >&3
    sleep 1
    echo "give $name minecraft:diamond_sword" >&3
    echo "give $name minecraft:diamond 16" >&3
    echo "give $name minecraft:elytra" >&3
    echo "give $name minecraft:firework_rocket 32" >&3
    echo "tell $name Eres op. /bounty admin ... para las herramientas de prueba." >&3
  done
) &
WATCHER_PID=$!

cat <<'INFO'

  ─────────────────────────────────────────────────────────────
   Conéctate a:  localhost          (o localhost:25565)
   Tu cliente necesita NeoForge 1.21.1. No necesitas el mod:
   es solo de servidor.

   Al entrar te doy op, espada, diamantes, elytra y cohetes.
   Dentro habrá 3 jugadores de prueba: Ana, Bob y Cleo.

   Escribe comandos del servidor aquí abajo. Ctrl+C para parar.
  ─────────────────────────────────────────────────────────────

INFO

# Lo que escribas aquí va a la consola del servidor.
while IFS= read -r cmd; do
  echo "$cmd" >&3
  [ "$cmd" = "stop" ] && break
done

wait $SERVER_PID 2>/dev/null
kill $WATCHER_PID 2>/dev/null
