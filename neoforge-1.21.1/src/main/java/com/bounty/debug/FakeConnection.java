package com.bounty.debug;

import io.netty.channel.ChannelHandlerContext;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.chat.Component;

/**
 * Una conexión que no lleva a ninguna parte, para los jugadores de prueba.
 *
 * <p>Un {@link net.minecraft.server.level.ServerPlayer} no se puede meter en el servidor sin
 * una conexión: {@code onPlayerConnect} le manda los paquetes de entrada nada más registrarlo. Esta
 * se los traga todos.
 *
 * <p>{@link #isConnected()} miente y dice que sí a propósito. La red de vanilla manda un latido cada pocos
 * segundos y desconecta al que no contesta; como aquí nadie contesta nunca, sin esta mentira el
 * jugador de prueba se caería solo al medio minuto. {@link #disconnect} tampoco hace nada, de modo
 * que el intento de echarlo se queda en intento y solo se le puede quitar a mano.
 */
public class FakeConnection extends Connection {
   private static final SocketAddress ADDRESS = new InetSocketAddress("0.0.0.0", 0);

   public FakeConnection() {
      super(PacketFlow.SERVERBOUND);
   }

   @Override
   public void channelActive(ChannelHandlerContext context) {
   }

   @Override
   public void channelInactive(ChannelHandlerContext context) {
   }

   @Override
   public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
   }

   @Override
   public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> state, T listener) {
   }

   @Override
   public void setupOutboundProtocol(ProtocolInfo<?> state) {
   }

   @Override
   public void setListenerForServerboundHandshake(PacketListener listener) {
   }

   @Override
   public void send(Packet<?> packet) {
   }

   @Override
   public void send(Packet<?> packet, PacketSendListener listener) {
   }

   @Override
   public void send(Packet<?> packet, PacketSendListener listener, boolean flush) {
   }

   @Override
   public void runOnceConnected(Consumer<Connection> task) {
   }

   @Override
   public void flushChannel() {
   }

   @Override
   public void tick() {
   }

   @Override
   public SocketAddress getRemoteAddress() {
      return ADDRESS;
   }

   @Override
   public String getLoggableAddress(boolean logIps) {
      return "fake";
   }

   @Override
   public void disconnect(Component reason) {
   }

   @Override
   public void disconnect(DisconnectionDetails info) {
   }

   @Override
   public boolean isConnected() {
      return true;
   }

   @Override
   public void handleDisconnection() {
   }
}
