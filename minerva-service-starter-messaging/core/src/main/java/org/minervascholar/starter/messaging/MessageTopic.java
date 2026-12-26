package org.minervascholar.starter.messaging;

import java.util.regex.Pattern;

public final class MessageTopic {

    public enum Kind {
        EVENT,
        COMMAND
    }

    private static final Pattern NAME = Pattern.compile("([a-z][a-z0-9-]*\\.[a-z][a-z0-9-]*)\\.v[1-9][0-9]*");
    private static final Pattern VERB = Pattern.compile("[a-z][a-z0-9-]*");

    private final String name;
    private final Kind kind;
    private final boolean protectedContent;
    private final String eventTypePrefix;

    private MessageTopic(String name, Kind kind, boolean protectedContent) {
        var matcher = NAME.matcher(name);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Topic name '" + name + "' does not follow <service>.<entity>.v<N>.");
        }
        this.name = name;
        this.kind = kind;
        this.protectedContent = protectedContent;
        this.eventTypePrefix = matcher.group(1) + ".";
    }

    public static MessageTopic events(String name) {
        return new MessageTopic(name, Kind.EVENT, false);
    }

    public static MessageTopic commands(String name) {
        return new MessageTopic(name, Kind.COMMAND, false);
    }

    public MessageTopic protectedContent() {
        return new MessageTopic(name, kind, true);
    }

    public String name() {
        return name;
    }

    public Kind kind() {
        return kind;
    }

    public boolean isProtected() {
        return protectedContent;
    }

    public boolean accepts(String eventType) {
        return eventType.startsWith(eventTypePrefix)
                && VERB.matcher(eventType.substring(eventTypePrefix.length())).matches();
    }

    @Override
    public String toString() {
        return name;
    }
}
