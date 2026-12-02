package com.credi.demo.application;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Orders database tables so that every referenced (parent) table precedes the tables that
 * reference it, which is the order required to re-insert rows without violating foreign keys.
 */
public final class TableOrdering {

    private TableOrdering() {
    }

    /**
     * Foreign key relation between two tables.
     *
     * @param child table holding the foreign key column
     * @param parent referenced table
     */
    public record ForeignKeyEdge(String child, String parent) {
    }

    /**
     * Returns the tables sorted parents-first using Kahn's algorithm with alphabetical tie-breaking.
     * Self references and edges to tables outside {@code tables} are ignored.
     *
     * @param tables tables to order
     * @param edges foreign key relations between tables
     * @return deterministic insertion order
     * @throws IllegalStateException if the relations contain a cycle
     */
    public static List<String> parentsFirst(Collection<String> tables, Collection<ForeignKeyEdge> edges) {
        Set<String> nodes = new TreeSet<>(tables);
        Map<String, Set<String>> parentsByChild = new HashMap<>();
        Map<String, Set<String>> childrenByParent = new HashMap<>();
        for (String node : nodes) {
            parentsByChild.put(node, new TreeSet<>());
            childrenByParent.put(node, new TreeSet<>());
        }
        for (ForeignKeyEdge edge : edges) {
            if (edge.child().equals(edge.parent())
                    || !nodes.contains(edge.child())
                    || !nodes.contains(edge.parent())) {
                continue;
            }
            parentsByChild.get(edge.child()).add(edge.parent());
            childrenByParent.get(edge.parent()).add(edge.child());
        }
        TreeSet<String> ready = new TreeSet<>();
        for (String node : nodes) {
            if (parentsByChild.get(node).isEmpty()) {
                ready.add(node);
            }
        }
        List<String> ordered = new ArrayList<>(nodes.size());
        while (!ready.isEmpty()) {
            String next = ready.pollFirst();
            ordered.add(next);
            for (String child : childrenByParent.get(next)) {
                Set<String> pending = parentsByChild.get(child);
                pending.remove(next);
                if (pending.isEmpty()) {
                    ready.add(child);
                }
            }
        }
        if (ordered.size() != nodes.size()) {
            throw new IllegalStateException("Foreign key cycle detected between demo tables.");
        }
        return ordered;
    }
}
