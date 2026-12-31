package net.minecraftforge.event;
public class TickEvent extends net.minecraftforge.eventbus.api.Event {
  public enum Phase { START, END }
  public final Phase phase = null;
  public static class ClientTickEvent extends TickEvent {}
}
