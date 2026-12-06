package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GraphNeighborsTest {

    @Test
    void middleHitLinksBothSides() {
        assertEquals(Arrays.asList(Long.valueOf(1L), Long.valueOf(3L)),
                GraphNeighbors.adjacent(Arrays.asList(Long.valueOf(1L), Long.valueOf(2L), Long.valueOf(3L)), Long.valueOf(2L)));
    }

    @Test
    void endsHaveOneNeighbor() {
        assertEquals(Collections.singletonList(Long.valueOf(2L)),
                GraphNeighbors.adjacent(Arrays.asList(Long.valueOf(1L), Long.valueOf(2L)), Long.valueOf(1L)));
        assertEquals(Collections.singletonList(Long.valueOf(1L)),
                GraphNeighbors.adjacent(Arrays.asList(Long.valueOf(1L), Long.valueOf(2L)), Long.valueOf(2L)));
    }

    @Test
    void unknownSeedAddsNothing() {
        assertEquals(Collections.emptyList(),
                GraphNeighbors.adjacent(Arrays.asList(Long.valueOf(4L)), Long.valueOf(9L)));
        assertEquals(Collections.emptyList(), GraphNeighbors.adjacent(null, Long.valueOf(1L)));
    }
}
