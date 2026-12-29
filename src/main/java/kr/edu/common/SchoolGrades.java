package kr.edu.common;

import java.util.List;
import java.util.stream.IntStream;

public final class SchoolGrades {
    public static final int FIRST = 1;
    public static final int LAST = 12;

    public record Grade(int number, String label) {
        public String band() {
            if (number <= 3) return "elementary-early";
            if (number <= 6) return "elementary-late";
            return number <= 9 ? "middle" : "high";
        }
    }
    public record School(String label, List<Grade> grades) {}

    private static final List<Grade> GRADES = IntStream.rangeClosed(FIRST, LAST).mapToObj(number ->
        new Grade(number, number <= 6 ? "초등 " + number + "학년"
            : number <= 9 ? "중등 " + (number - 6) + "학년" : "고등 " + (number - 9) + "학년")).toList();
    private static final List<School> SCHOOLS = List.of(new School("초등학교", GRADES.subList(0, 6)),
        new School("중학교", GRADES.subList(6, 9)), new School("고등학교", GRADES.subList(9, 12)));

    public static Grade grade(int number) {
        Input.require(number >= FIRST && number <= LAST, "학년을 확인해 주세요.");
        return GRADES.get(number - FIRST);
    }

    public static List<School> schools() { return SCHOOLS; }

    private SchoolGrades() {}
}
