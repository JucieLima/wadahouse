package br.com.wadahouse.view;

import javafx.event.Event;
import javafx.event.EventType;

/** A page publishes its visible functional context to the shared application shell. */
public final class PageContextEvent extends Event {
    public static final EventType<PageContextEvent> CHANGED = new EventType<>(Event.ANY, "PAGE_CONTEXT_CHANGED");
    private final String title;
    private final Runnable parent;
    public PageContextEvent(String title, Runnable parent) {
        super(CHANGED); this.title = title; this.parent = parent;
    }
    public String title() { return title; }
    public Runnable parent() { return parent; }
}
