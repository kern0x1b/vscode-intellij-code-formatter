package io.github.kern0x1b.ideaformat.config;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * An {@code .editorconfig} section glob, matched against a slash-separated relative path.
 *
 * <p>The glob is compiled to a small program for a Thompson NFA and matched by simulating all of its states at once,
 * one input character at a time. A match therefore takes time proportional to {@code path length * program size},
 * whatever the glob looks like. A backtracking regular expression takes polynomial or exponential time on globs such
 * as {@code **a**a**a**b}, and a hostile {@code .editorconfig} in a cloned repository must not be able to hang the
 * formatter, a hook or a pre-commit run.</p>
 *
 * <p>Syntax (the EditorConfig specification): {@code *} any run of characters except {@code /}, {@code **} any run of
 * characters, {@code ?} one character except {@code /}, {@code [seq]} and {@code [!seq]} a character class,
 * {@code {a,b}} a choice, {@code {n1..n2}} an integer range, {@code \} escapes the next character. A glob without a
 * slash matches at any depth; a leading slash is dropped. An unmatched {@code [} or {@code {} is literal text.</p>
 */
final class Glob {

    /** Limit on the length of a glob. */
    static final int MAX_GLOB_LENGTH = 256;
    /** Limit on the members of a {@code {n1..n2}} range, keeping the program small. */
    static final long MAX_RANGE_SIZE = 1000;
    /**
     * Limit on the size of the compiled program: every path character costs one pass over it, and a glob of 256
     * characters could otherwise hold dozens of 1000-member ranges.
     */
    static final int MAX_PROGRAM_SIZE = 20000;

    private enum Op { CHAR, ANY, ANY_BUT_SLASH, CLASS, SPLIT, JUMP, MATCH }

    /** One instruction; {@code first} and {@code second} are jump targets, or the character of {@code CHAR}. */
    private static final class Instruction {
        final Op op;
        int first;
        int second;
        int[] classRanges; // pairs {low, high} of code points
        boolean negated;

        Instruction(Op op, int first, int second) {
            this.op = op;
            this.first = first;
            this.second = second;
        }

        boolean accepts(int codePoint) {
            return switch (op) {
                case CHAR -> codePoint == first;
                case ANY -> true;
                case ANY_BUT_SLASH -> codePoint != '/';
                case CLASS -> {
                    var inside = false;
                    for (var k = 0; k < classRanges.length && !inside; k += 2) {
                        inside = codePoint >= classRanges[k] && codePoint <= classRanges[k + 1];
                    }
                    yield inside != negated;
                }
                default -> false;
            };
        }
    }

    private final Instruction[] program;

    private Glob(List<Instruction> program) {
        this.program = program.toArray(new Instruction[0]);
    }

    /**
     * Compiles a section glob.
     *
     * @throws IllegalArgumentException if the glob is longer than {@value #MAX_GLOB_LENGTH} characters, has a numeric
     *                                  range of {@value #MAX_RANGE_SIZE} members or more, compiles to more than
     *                                  {@value #MAX_PROGRAM_SIZE} instructions, or has an empty or reversed
     *                                  character class
     */
    static Glob compile(String glob) {
        if (glob.length() > MAX_GLOB_LENGTH) {
            throw new IllegalArgumentException("Too long .editorconfig glob '" + glob + "'");
        }
        var anchored = glob.contains("/");
        var body = glob.startsWith("/") ? glob.substring(1) : glob;
        var code = new ArrayList<Instruction>();
        if (!anchored) {
            // (?:.*/)?  - the file may sit in any directory below the .editorconfig
            var optional = emit(code, Op.SPLIT, 1, 0);
            emitStar(code, Op.ANY);
            emit(code, Op.CHAR, '/', 0);
            optional.second = code.size();
        }
        translate(body, code, 0, body.length());
        emit(code, Op.MATCH, 0, 0);
        return new Glob(code);
    }

    /** Whether the whole {@code path} matches, in time proportional to the path length times the glob length. */
    boolean matches(String path) {
        var current = new StateSet(program.length);
        var next = new StateSet(program.length);
        current.add(program, 0);
        for (var offset = 0; offset < path.length() && !current.isEmpty(); ) {
            var codePoint = path.codePointAt(offset);
            offset += Character.charCount(codePoint);
            next.clear();
            for (var k = 0; k < current.size; k++) {
                var pc = current.states[k];
                if (program[pc].accepts(codePoint)) {
                    next.add(program, pc + 1);
                }
            }
            var swap = current;
            current = next;
            next = swap;
        }
        return current.contains(program.length - 1);
    }

    /** A set of program positions with their epsilon closure (jumps and splits followed on insertion). */
    private static final class StateSet {
        final int[] states;
        final boolean[] present;
        final int[] pending;
        int size;

        StateSet(int programLength) {
            states = new int[programLength];
            present = new boolean[programLength];
            pending = new int[2 * programLength + 1];
        }

        boolean isEmpty() {
            return size == 0;
        }

        boolean contains(int pc) {
            return present[pc];
        }

        void clear() {
            java.util.Arrays.fill(present, false);
            size = 0;
        }

        void add(Instruction[] program, int start) {
            var top = 0;
            pending[top++] = start;
            while (top > 0) {
                var pc = pending[--top];
                if (present[pc]) {
                    continue;
                }
                present[pc] = true;
                var instruction = program[pc];
                switch (instruction.op) {
                    case JUMP -> pending[top++] = instruction.first;
                    case SPLIT -> {
                        pending[top++] = instruction.second;
                        pending[top++] = instruction.first;
                    }
                    default -> states[size++] = pc;
                }
            }
        }
    }

    private static Instruction emit(List<Instruction> code, Op op, int first, int second) {
        if (code.size() >= MAX_PROGRAM_SIZE) {
            throw new IllegalArgumentException("Too complex .editorconfig glob: more than " + MAX_PROGRAM_SIZE
                    + " instructions");
        }
        var instruction = new Instruction(op, first, second);
        code.add(instruction);
        return instruction;
    }

    /** {@code x*}: a loop over the instruction {@code op}. */
    private static void emitStar(List<Instruction> code, Op op) {
        var split = code.size();
        emit(code, Op.SPLIT, split + 1, split + 3);
        emit(code, op, 0, 0);
        emit(code, Op.JUMP, split, 0);
    }

    private static void translate(String glob, List<Instruction> code, int from, int to) {
        for (var i = from; i < to; ) {
            var c = glob.charAt(i);
            switch (c) {
                case '*' -> {
                    var run = 1;
                    while (i + run < to && glob.charAt(i + run) == '*') {
                        run++;
                    }
                    i += run;
                    emitStar(code, run > 1 ? Op.ANY : Op.ANY_BUT_SLASH);
                }
                case '?' -> {
                    emit(code, Op.ANY_BUT_SLASH, 0, 0);
                    i++;
                }
                case '[' -> {
                    var close = glob.indexOf(']', i + 1);
                    if (close < 0 || close >= to) {
                        emit(code, Op.CHAR, '[', 0);
                    } else {
                        code.add(characterClass(glob, glob.substring(i + 1, close)));
                        i = close;
                    }
                    i++;
                }
                case '{' -> {
                    var close = matchingBrace(glob, i, to);
                    if (close < 0) {
                        emit(code, Op.CHAR, '{', 0);
                        i++;
                    } else {
                        translateChoice(glob, code, i, close);
                        i = close + 1;
                    }
                }
                case '\\' -> {
                    if (i + 1 < to) {
                        var literal = glob.codePointAt(i + 1);
                        emit(code, Op.CHAR, literal, 0);
                        i += 1 + Character.charCount(literal);
                    } else {
                        i++;
                    }
                }
                default -> {
                    var literal = glob.codePointAt(i);
                    emit(code, Op.CHAR, literal, 0);
                    i += Character.charCount(literal);
                }
            }
        }
    }

    private static void translateChoice(String glob, List<Instruction> code, int open, int close) {
        var body = glob.substring(open + 1, close);
        var range = Pattern.compile("(-?\\d+)\\.\\.(-?\\d+)").matcher(body);
        var alternatives = new ArrayList<Runnable>();
        if (range.matches()) {
            var first = Math.min(parseBound(range.group(1), glob), parseBound(range.group(2), glob));
            var last = Math.max(parseBound(range.group(1), glob), parseBound(range.group(2), glob));
            // both bounds are within +-10^15, so the difference cannot overflow
            if (last - first >= MAX_RANGE_SIZE) {
                throw new IllegalArgumentException("Numeric range {" + body + "} in .editorconfig glob '"
                        + glob + "' has more than " + MAX_RANGE_SIZE + " members");
            }
            for (var k = 0L; k <= last - first; k++) {
                var digits = Long.toString(first + k);
                alternatives.add(() -> digits.chars().forEach(d -> emit(code, Op.CHAR, d, 0)));
            }
        } else {
            for (var alternative : splitAlternatives(glob, open, close)) {
                alternatives.add(() -> translate(glob, code, alternative[0], alternative[1]));
            }
        }
        var jumpsToEnd = new ArrayList<Instruction>();
        for (var k = 0; k < alternatives.size(); k++) {
            var last = k == alternatives.size() - 1;
            Instruction split = null;
            if (!last) {
                split = emit(code, Op.SPLIT, code.size() + 1, 0);
            }
            alternatives.get(k).run();
            if (!last) {
                jumpsToEnd.add(emit(code, Op.JUMP, 0, 0));
                split.second = code.size();
            }
        }
        jumpsToEnd.forEach(jump -> jump.first = code.size());
    }

    /** A range bound; numbers beyond 15 digits are far outside any usable range and would overflow its size check. */
    private static long parseBound(String number, String glob) {
        if (number.replace("-", "").length() > 15) {
            throw new IllegalArgumentException("Numeric range bound " + number + " in .editorconfig glob '" + glob
                    + "' is too large");
        }
        return Long.parseLong(number);
    }

    /** {@code body} is the text between the brackets; a leading {@code !} negates, {@code a-z} is a range. */
    private static Instruction characterClass(String glob, String body) {
        var negated = body.startsWith("!");
        var members = body.substring(negated ? 1 : 0).codePoints().toArray();
        if (members.length == 0) {
            throw new IllegalArgumentException("Invalid .editorconfig glob '" + glob + "': empty character class");
        }
        var ranges = new ArrayList<Integer>();
        for (var k = 0; k < members.length; k++) {
            var low = members[k];
            var high = low;
            if (k + 2 < members.length && members[k + 1] == '-') {
                high = members[k + 2];
                if (high < low) {
                    throw new IllegalArgumentException("Invalid .editorconfig glob '" + glob + "': reversed range in a character class");
                }
                k += 2;
            }
            ranges.add(low);
            ranges.add(high);
        }
        var instruction = new Instruction(Op.CLASS, 0, 0);
        instruction.classRanges = ranges.stream().mapToInt(Integer::intValue).toArray();
        instruction.negated = negated;
        return instruction;
    }

    /** The index of the {@code ]} closing the character class opened at {@code open}, or {@code open} if none. */
    private static int skipCharacterClass(String glob, int open, int limit) {
        var close = glob.indexOf(']', open + 1);
        return close >= 0 && close < limit ? close : open;
    }

    /**
     * The index of the {@code }} closing the {@code {} at {@code open}, or -1 if it is unmatched. An escaped
     * character and a character class are literal text, as in {@link #splitAlternatives}.
     */
    private static int matchingBrace(String glob, int open, int limit) {
        var depth = 0;
        for (var i = open; i < limit; i++) {
            var c = glob.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '[') {
                i = skipCharacterClass(glob, i, limit);
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The {@code [from, to)} ranges of the top-level alternatives of the {@code {a,b}} choice between {@code open}
     * and {@code close}: escaped characters, character classes and nested groups never split.
     */
    private static List<int[]> splitAlternatives(String glob, int open, int close) {
        var alternatives = new ArrayList<int[]>();
        var start = open + 1;
        var depth = 0;
        for (var j = open + 1; j < close; j++) {
            var c = glob.charAt(j);
            if (c == '\\') {
                j++;
            } else if (c == '[') {
                j = skipCharacterClass(glob, j, close);
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
            } else if (c == ',' && depth == 0) {
                alternatives.add(new int[] {start, j});
                start = j + 1;
            }
        }
        alternatives.add(new int[] {start, close});
        return alternatives;
    }
}
