package com.clinicbot.service;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
* Canonical form for general FAQ cache keys. This is deliberately conservative:
* it removes greetings/politeness and question framing, but keeps every
* content word and number so different treatments, dates, or quantities do
* not collapse into one cached answer.
*/
public final class FaqCacheNormalizer {

private static final String[] LEADING_FILLER = {
"hi", "hello", "hey", "halo", "hai", "good morning", "good afternoon", "good evening",
"selamat pagi", "selamat petang", "selamat malam", "please", "pls", "tolong",
"你好", "您好", "哈咯", "哈喽", "嗨", "早上好", "下午好", "晚上好", "请问"
};

private static final Set<String> STOP = new HashSet<String>();
static {
String[] words = {
"a", "an", "the", "is", "are", "was", "were", "do", "does", "did", "can", "could",
"i", "me", "my", "we", "you", "your", "please", "pls", "thanks", "thank", "tq",
"what", "when", "where", "who", "why", "how", "which", "about", "for", "of", "to",
"ada", "kah", "ke", "apa", "bila", "mana", "siapa", "kenapa", "bagaimana", "macam",
"saya", "kami", "anda", "awak", "tolong", "terima", "kasih"
};
for (String word: words) {
STOP.add(word);
}
}

private FaqCacheNormalizer() {
}

public static String normalize(String question) {
if (question == null) {
return "";
}
String text = question.toLowerCase(Locale.ROOT).trim();
text = text.replaceAll("[\\p{Punct}，。！？、；：‘’“”《》（）]+", " ");
text = text.replaceAll("\\s+", " ").trim();
boolean changed = true;
while (changed &&!text.isEmpty()) {
changed = false;
for (String filler: LEADING_FILLER) {
if (text.equals(filler)) {
return "";
}
if (text.startsWith(filler + " ")) {
text = text.substring(filler.length()).trim();
changed = true;
}
}
}
StringBuilder out = new StringBuilder();
for (String token: text.split(" ")) {
if (token.isEmpty() || STOP.contains(token)) {
continue;
}
if (out.length() > 0) {
out.append(' ');
}
out.append(token);
}
return out.toString();
}

public static boolean sameQuestion(String left, String right) {
String a = normalize(left);
return!a.isEmpty() && a.equals(normalize(right));
}

/**
* Token overlap guard for the slightly relaxed semantic-cache tier.
* Numbers must match exactly; content-token Jaccard must be high.
*/
public static boolean closeEnough(String left, String right) {
String a = normalize(left);
String b = normalize(right);
if (a.isEmpty() || b.isEmpty()) {
return false;
}
if (a.equals(b)) {
return true;
}
Set<String> leftTokens = tokens(a);
Set<String> rightTokens = tokens(b);
if (!numbers(leftTokens).equals(numbers(rightTokens))) {
return false;
}
Set<String> union = new HashSet<String>(leftTokens);
union.addAll(rightTokens);
if (union.isEmpty()) {
return false;
}
int intersection = 0;
for (String token: leftTokens) {
if (rightTokens.contains(token)) {
intersection++;
}
}
return (double) intersection / (double) union.size() >= 0.65d;
}

private static Set<String> tokens(String normalized) {
Set<String> out = new HashSet<String>();
for (String token: normalized.split(" ")) {
if (!token.isEmpty()) {
out.add(token);
}
}
return out;
}

private static Set<String> numbers(Set<String> tokens) {
Set<String> out = new HashSet<String>();
for (String token: tokens) {
if (token.matches(".*\\d.*")) {
out.add(token);
}
}
return out;
}
}
