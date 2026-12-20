package com.clinicbot.service;

import lombok.Getter;
import lombok.Setter;

/** One retrieved company note, with the scores used to decide if it may enter the prompt. */
@Getter
@Setter
public class RagPassage {

    private String content;
    /** Document title stored on the chunk, or the chunk title when that is all that was saved. */
    private String title;
    /** Source already stored on the chunk. Left empty when the chunk has none. */
    private String source;
    private double cosine;
    private double lexical;
    private boolean keyword;
    private boolean neighbor;
}
