package org.minervascholar.starter.messaging;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class TopicDeclarations {

    private final List<TopicDeclaration> all;

    public TopicDeclarations(List<TopicDeclaration> declarations) {
        Set<String> names = new HashSet<>();
        for (TopicDeclaration declaration : declarations) {
            if (!names.add(declaration.topic().name())) {
                throw new IllegalStateException("Topic '" + declaration.topic() + "' is declared more than once.");
            }
        }
        this.all = List.copyOf(declarations);
    }

    public List<TopicDeclaration> all() {
        return all;
    }
}
