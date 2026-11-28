# Qué probar a mano

> **NeoForge 1.21.1 · Java 21.** El backport desde Fabric 26.1.2 está en la rama `fabric-26.1`; el
> detalle de qué cambió, en [`../warmod/PORTING.md`](../warmod/PORTING.md).

El servidor y la caza ya están probados de forma automática: orden, avistamientos, marca de combate,
muerte a manos de otro, destierro, reaparición en la isla, fuga, desconexión en combate y guardado en
disco. Lo de abajo es lo que **no se puede probar sin ratón** y sigue sin verificar.

Arranca con `./test-server.sh` y conéctate a `localhost`.

## 1. El cofre de depósito  ← lo más importante

    /bounty place Ana

Se abre un cofre. Mete cosas y ciérralo.

- [ ] Lo que metiste **desaparece de tu inventario** y no vuelve.
- [ ] Sale el anuncio de que Ana está en busca y captura.
- [ ] Cerrar el cofre **vacío** no crea nada y avisa.
- [ ] Cierra con algo **en el cursor**: debe volver a tu inventario, no perderse.
- [ ] `/bounty add ana` deja **añadir** más, y no hay forma de sacar nada.

## 2. El tablón

    /bounty

- [ ] Sale la cabeza de Ana con su piel.
- [ ] **Clic izquierdo** → te da una brújula que apunta al último avistamiento.
- [ ] **Clic derecho** → la crónica en el chat, con fecha del servidor y la real entre paréntesis.
- [ ] No se puede sacar ninguna cabeza del tablón ni mover tu propio inventario.

## 3. La perla

    /bounty admin capture Ana <tu nombre>
    /bounty
    (clic derecho en la cabeza → recoges la perla)

- [ ] La perla se llama "Perla de Ana" y brilla.
- [ ] **Clic derecho**: Ana aparece a tu lado y la perla se gasta. **No se lanza** como una perla normal.
- [ ] Ana deja de figurar como presa: `/bounty admin state`.

Y la perla muerta:

    /bounty admin capture Bob <tu nombre>
    /bounty admin pearl bob
    /bounty admin cell Bob     (para verle allí)
    tp Bob 0 100 0             (desde la consola: se fuga)

- [ ] La perla de Bob **se deshace sola** en tu inventario y te avisa.

## 4. Avistamientos de verdad

Con una orden abierta sobre ti (`/bounty admin place <tu nombre> Ana`), comprueba que cada uno anuncia
en el chat. Recuerda que **el mismo motivo no repite** mientras dure la marca: usa
`/bounty admin tag <tu nombre>` para ver cuánto queda, o espera a que caduque.

- [ ] Prender TNT con mechero
- [ ] Acercarte a un aldeano (16 bloques y que te vea)
- [ ] Encender un portal al End
- [ ] Invocar un wither
- [ ] Reventar una cama en el Nether
- [ ] Reventar un cristal del End
- [ ] Entrar en territorio de una nación **(necesita warmod instalado)**

## 5. La marca de combate

- [ ] Sale el contador **encima de la barra de experiencia** y baja.
- [ ] Con la marca puesta, **los cohetes no funcionan** volando con elytra.
- [ ] Que Ana te pegue (`/bounty admin player Ana attack <tu nombre>`) **reinicia** la cuenta a 10:00.
- [ ] Sin marca, los cohetes funcionan con normalidad.

## 6. Naciones y facciones  (necesita warmod)

- [ ] `/bounty place Ana nation <tu nación>` solo te deja si la lideras.
- [ ] Otro miembro de la nación puede `/bounty add` y recoger la perla.
- [ ] `/bounty place Ana faction <facción>` solo si lideras alguna nación de dentro.

## Si algo va mal

    /bounty admin state     lo que hay en memoria
    /bounty admin reset     borrón y cuenta nueva

El log completo queda en `run/server-test.log`.
