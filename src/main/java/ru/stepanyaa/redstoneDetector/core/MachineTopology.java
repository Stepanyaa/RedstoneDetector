package ru.stepanyaa.redstoneDetector.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MachineTopology {
    private static final long NODE_TTL_MS = 15000L;
    private static final long LINK_TTL_MS = 12000L;
    private static final int MAX_NODES = 256;

    private static final class Node {
        final int x;
        final int y;
        final int z;
        final String family;
        String facing;
        long lastSeen;
        long firstSeen;
        int events;

        Node(int x, int y, int z, String family, String facing, long now) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.family = family;
            this.facing = facing;
            this.lastSeen = now;
            this.firstSeen = now;
            this.events = 1;
        }
    }

    public static final class Snapshot {
        private final int nodes;
        private final int edges;
        private final int components;
        private final String machineType;

        Snapshot(int nodes, int edges, int components, String machineType) {
            this.nodes = nodes;
            this.edges = edges;
            this.components = components;
            this.machineType = machineType;
        }

        public int nodes() { return nodes; }
        public int edges() { return edges; }
        public int components() { return components; }
        public String machineType() { return machineType; }
        public boolean hasCycle() { return edges >= nodes && nodes > 0; }
    }

    private final Map<String, Node> nodes = new HashMap<String, Node>();
    private final Map<String, Map<String, Long>> transferGraph =
            new HashMap<String, Map<String, Long>>();
    private Snapshot lastSnapshot = new Snapshot(0, 0, 0, null);
    private long lastAnalysis;

    public synchronized void record(int x, int y, int z, String blockType,
                                    String facing, long now) {
        String family = family(blockType);
        if (family == null) return;
        prune(now);
        String key = key(x, y, z);
        Node node = nodes.get(key);
        if (node == null) {
            if (nodes.size() >= MAX_NODES) evictOldest();
            node = new Node(x, y, z, family, facing == null ? "" : facing.toUpperCase(), now);
            nodes.put(key, node);
        } else {
            node.lastSeen = now;
            node.events++;
            if (facing != null && !facing.isEmpty()) node.facing = facing.toUpperCase();
        }
    }

    public synchronized void recordTransfer(int fromX, int fromY, int fromZ,
                                            int toX, int toY, int toZ, long now) {
        if (fromX == toX && fromY == toY && fromZ == toZ) return;
        record(fromX, fromY, fromZ, "HOPPER", "", now);
        record(toX, toY, toZ, "HOPPER", "", now);
        String from = key(fromX, fromY, fromZ);
        String to = key(toX, toY, toZ);
        Map<String, Long> links = transferGraph.get(from);
        if (links == null) {
            links = new HashMap<String, Long>();
            transferGraph.put(from, links);
        }
        links.put(to, now);
    }

    public synchronized Snapshot analyze(long now) {
        if (now - lastAnalysis < 1000L) return lastSnapshot;
        lastAnalysis = now;
        prune(now);

        Map<String, Node> active = new HashMap<String, Node>();
        for (Map.Entry<String, Node> entry : nodes.entrySet()) {
            if (now - entry.getValue().lastSeen <= 5000L) active.put(entry.getKey(), entry.getValue());
        }
        if (active.isEmpty()) {
            lastSnapshot = new Snapshot(0, 0, 0, null);
            return lastSnapshot;
        }

        Map<String, List<String>> graph = new HashMap<String, List<String>>();
        for (String key : active.keySet()) graph.put(key, new ArrayList<String>());
        int edgeCount = 0;
        for (Node node : active.values()) {
            String from = key(node.x, node.y, node.z);
            edgeCount += connect(graph, active, from, node.x + 1, node.y, node.z);
            edgeCount += connect(graph, active, from, node.x, node.y + 1, node.z);
            edgeCount += connect(graph, active, from, node.x, node.y, node.z + 1);
        }

        Set<String> visited = new HashSet<String>();
        int componentCount = 0;
        String confirmed = null;
        for (String start : graph.keySet()) {
            if (!visited.add(start)) continue;
            componentCount++;
            List<Node> component = new ArrayList<Node>();
            ArrayDeque<String> queue = new ArrayDeque<String>();
            queue.add(start);
            int componentEdgesTwice = 0;
            while (!queue.isEmpty()) {
                String current = queue.removeFirst();
                Node n = active.get(current);
                if (n != null) component.add(n);
                List<String> adjacent = graph.get(current);
                if (adjacent == null) continue;
                componentEdgesTwice += adjacent.size();
                for (String next : adjacent) if (visited.add(next)) queue.addLast(next);
            }
            int edges = componentEdgesTwice / 2;
            String detected = classifyComponent(component, edges);
            if (priority(detected) > priority(confirmed)) confirmed = detected;
        }

        if (hasHopperTransferCycle(now)) confirmed = "hopper_clock";
        lastSnapshot = new Snapshot(active.size(), edgeCount, componentCount, confirmed);
        return lastSnapshot;
    }

    private int connect(Map<String, List<String>> graph, Map<String, Node> active,
                        String from, int x, int y, int z) {
        String to = key(x, y, z);
        if (!active.containsKey(to)) return 0;
        graph.get(from).add(to);
        graph.get(to).add(from);
        return 1;
    }

    private String classifyComponent(List<Node> component, int edges) {
        if (component.size() < 3) return null;
        int pistons = 0, observers = 0, comparators = 0, repeaters = 0;
        int dust = 0, hoppers = 0, redstone = 0;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        boolean horizontalPiston = false;
        boolean verticalPiston = false;
        boolean dustAboveVerticalPiston = false;
        int repeatedObserverEvents = 0;
        for (Node n : component) {
            minX = Math.min(minX, n.x); maxX = Math.max(maxX, n.x);
            minY = Math.min(minY, n.y); maxY = Math.max(maxY, n.y);
            minZ = Math.min(minZ, n.z); maxZ = Math.max(maxZ, n.z);
            if ("PISTON".equals(n.family)) {
                pistons++;
                if (containsAny(n.facing, "NORTH", "SOUTH", "EAST", "WEST")) horizontalPiston = true;
                if (containsAny(n.facing, "UP", "DOWN")) {
                    verticalPiston = true;
                    for (Node other : component) {
                        if (other.x == n.x && other.y == n.y + 1 && other.z == n.z
                                && ("DUST".equals(other.family) || "REDSTONE".equals(other.family)
                                || "REPEATER".equals(other.family) || "COMPARATOR".equals(other.family))) {
                            dustAboveVerticalPiston = true;
                        }
                    }
                }
            } else if ("OBSERVER".equals(n.family)) {
                observers++;
                repeatedObserverEvents += n.events;
            } else if ("COMPARATOR".equals(n.family)) comparators++;
            else if ("REPEATER".equals(n.family)) repeaters++;
            else if ("DUST".equals(n.family)) dust++;
            else if ("HOPPER".equals(n.family)) hoppers++;
            else if ("REDSTONE".equals(n.family)) redstone++;
        }
        boolean cycle = edges >= component.size();
        if (pistons >= 2 && observers >= 1 && horizontalPiston
                && maxY - minY <= 1 && (maxX - minX >= 2 || maxZ - minZ >= 2)) {
            return "flying_machine";
        }
        if (verticalPiston && dustAboveVerticalPiston) return "quasi_connectivity";
        if (cycle && comparators >= 1 && dust + redstone >= 1) return "comparator_loop";
        if (cycle && observers >= 1 && (observers >= 2 || repeatedObserverEvents >= 8)
                && (dust + redstone + repeaters + comparators) >= 1) return "observer_clock";
        return null;
    }

    private boolean hasHopperTransferCycle(long now) {
        if (transferGraph.size() < 2) return false;
        Map<String, Set<String>> graph = new HashMap<String, Set<String>>();
        for (Map.Entry<String, Map<String, Long>> entry : transferGraph.entrySet()) {
            Set<String> outgoing = new HashSet<String>();
            for (Map.Entry<String, Long> link : entry.getValue().entrySet()) {
                if (now - link.getValue() <= LINK_TTL_MS) outgoing.add(link.getKey());
            }
            if (!outgoing.isEmpty()) graph.put(entry.getKey(), outgoing);
        }
        for (String start : graph.keySet()) {
            ArrayDeque<String> queue = new ArrayDeque<String>();
            Set<String> visited = new HashSet<String>();
            queue.add(start);
            visited.add(start);
            while (!queue.isEmpty()) {
                String current = queue.removeFirst();
                Set<String> next = graph.get(current);
                if (next == null) continue;
                for (String target : next) {
                    if (start.equals(target)) return true;
                    if (visited.add(target)) queue.addLast(target);
                }
            }
        }
        return false;
    }

    private void prune(long now) {
        Iterator<Map.Entry<String, Node>> iterator = nodes.entrySet().iterator();
        while (iterator.hasNext()) {
            if (now - iterator.next().getValue().lastSeen > NODE_TTL_MS) iterator.remove();
        }
        Iterator<Map.Entry<String, Map<String, Long>>> outer = transferGraph.entrySet().iterator();
        while (outer.hasNext()) {
            Map<String, Long> links = outer.next().getValue();
            Iterator<Map.Entry<String, Long>> inner = links.entrySet().iterator();
            while (inner.hasNext()) if (now - inner.next().getValue() > LINK_TTL_MS) inner.remove();
            if (links.isEmpty()) outer.remove();
        }
    }

    private void evictOldest() {
        String oldestKey = null;
        long oldest = Long.MAX_VALUE;
        for (Map.Entry<String, Node> entry : nodes.entrySet()) {
            if (entry.getValue().lastSeen < oldest) {
                oldest = entry.getValue().lastSeen;
                oldestKey = entry.getKey();
            }
        }
        if (oldestKey != null) nodes.remove(oldestKey);
    }

    private static String family(String type) {
        if (type == null) return null;
        String value = type.toUpperCase();
        if (value.contains("OBSERVER")) return "OBSERVER";
        if (value.contains("COMPARATOR")) return "COMPARATOR";
        if (value.contains("REPEATER")) return "REPEATER";
        if (value.contains("PISTON")) return "PISTON";
        if (value.contains("HOPPER")) return "HOPPER";
        if (value.contains("CRAFTER")) return "CRAFTER";
        if (value.equals("REDSTONE") || value.endsWith(":REDSTONE_WIRE") || value.contains("REDSTONE_WIRE")) return "DUST";
        if (value.contains("REDSTONE_BLOCK")) return "REDSTONE";
        if (value.contains("DISPENSER") || value.contains("DROPPER")) return "TRANSPORT";
        return null;
    }

    private static boolean containsAny(String source, String... values) {
        if (source == null) return false;
        for (String value : values) if (source.contains(value)) return true;
        return false;
    }

    private static int priority(String type) {
        if (type == null) return 0;
        if ("hopper_clock".equals(type)) return 5;
        if ("flying_machine".equals(type)) return 4;
        if ("quasi_connectivity".equals(type)) return 3;
        if ("comparator_loop".equals(type)) return 2;
        if ("observer_clock".equals(type)) return 1;
        return 0;
    }

    private static String key(int x, int y, int z) {
        return x + "," + y + "," + z;
    }
}
