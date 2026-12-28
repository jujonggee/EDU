package kr.edu.learning;

import java.util.concurrent.ThreadLocalRandom;

public enum Concept {
    FRACTIONS("분수의 나눗셈"),
    EQUATIONS("일차방정식"),
    PERCENT("백분율");

    private final String label;
    Concept(String label) { this.label = label; }
    public String label() { return label; }

    Exercise generate() {
        var random = ThreadLocalRandom.current();
        return switch (this) {
            case FRACTIONS -> exercise(random.nextInt(2, 16), random.nextInt(2, 12));
            case EQUATIONS -> {
                int addend = random.nextInt(2, 31);
                yield exercise(addend, addend + random.nextInt(1, 41));
            }
            case PERCENT -> exercise(20 * random.nextInt(1, 21), 5 * random.nextInt(1, 20));
        };
    }

    Exercise exercise(int a, int b) {
        return switch (this) {
            case FRACTIONS -> new Exercise(a, b, "%d ÷ (1/%d)의 값은?".formatted(a, b), a * b,
                "1/%d가 모여 1이 되려면 몇 개가 필요할까요?".formatted(b),
                "단위분수로 나눌 때는 분모를 곱합니다. %d × %d = %d".formatted(a, b, a * b));
            case EQUATIONS -> new Exercise(a, b, "x + %d = %d에서 x의 값은?".formatted(a, b), b - a,
                "양변에 같은 연산을 적용해서 왼쪽에 x만 남겨 볼까요?",
                "양변에서 %d를 빼면 x = %d입니다.".formatted(a, b - a));
            case PERCENT -> new Exercise(a, b, "%d의 %d%%는 얼마인가요?".formatted(a, b), a * b / 100,
                "백분율을 분모가 100인 분수로 바꿔 전체에 곱해 볼까요?",
                "%d × %d ÷ 100 = %d입니다.".formatted(a, b, a * b / 100));
        };
    }

    record Exercise(int left, int right, String question, int answer, String hint, String explanation) { }
}