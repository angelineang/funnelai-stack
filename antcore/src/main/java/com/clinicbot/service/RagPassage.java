package com.clinicbot.service;

import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** One retrieved company note, with the scores used to decide if it may enter the prompt. */
@Getter
@Setter
public class RagPassage {

    private String content;
    /** Document title stored on the chunk, or the chunk title when that is all that was saved. */
    private String title;
    /** Source already stored on the chunk. Left empty when the chunk has none. */
    private String source;
    /** Shared by chunks from one upload. Used to keep the newest price for an item. */
    private String documentKey;
    /** When this chunk was stored. */
    private Instant uploadedAt;
    private double cosine;
    private double lexical;
    private boolean keyword;
    private boolean neighbor;
    // Stage B governance metadata copied from the stored chunk, used by
    // conflict filtering (newest effective version wins).
    private Integer version;
    private Instant effectiveAt;
    private String sectionPath;
    private boolean superseded;
    // Stage C trace identity + scores: which stored chunk this was and how
    // each retrieval stage scored it. Null/0 when the source row is unknown
    // (for example a passage rebuilt from cache text).
    private Long chunkId;
    /** Final fused score (cosine+BM25, RRF, or keyword BM25) before rerank. */
    private double score;
    /** Cross-encoder relevance when rerank ran; null when it did not. */
    private Double rerankScore;
    // Curated tenant-memory identity (null/false for knowledge chunks).
    // Memory passages rank ahead of chunks and win conflicts with stale chunks.
    private Long memoryId;
    private String memoryCategory;
    private Integer memoryVersion;
    private boolean curatedMemory;
}
