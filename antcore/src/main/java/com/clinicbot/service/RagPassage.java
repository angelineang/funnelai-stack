package com.clinicbot.service;

import lombok.Getter;
import lombok.Setter;

/** One retrieved company note, with the scores used to decide if it may enter the prompt. */
@Getter
@Setter
public class RagPassage {

    private String content;
    private double cosine;
    private double lexical;
    private boolean keyword;
    private boolean neighbor;
}
