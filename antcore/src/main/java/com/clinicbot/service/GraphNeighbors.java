package com.clinicbot.service;

import java.util.ArrayList;
import java.util.List;

/** One hop along a document: the chunk before and the chunk after a hit. */
public final class GraphNeighbors {

    private GraphNeighbors() {
    }

    public static List<Long> adjacent(List<Long> orderedIds, Long seedId) {
        List<Long> out = new ArrayList<Long>();
        if (orderedIds == null || seedId == null) {
            return out;
        }
        int at = -1;
        for (int i = 0; i < orderedIds.size(); i++) {
            if (seedId.equals(orderedIds.get(i))) {
                at = i;
                break;
            }
        }
        if (at < 0) {
            return out;
        }
        if (at > 0 && orderedIds.get(at - 1) != null) {
            out.add(orderedIds.get(at - 1));
        }
        if (at + 1 < orderedIds.size() && orderedIds.get(at + 1) != null) {
            out.add(orderedIds.get(at + 1));
        }
        return out;
    }
}
