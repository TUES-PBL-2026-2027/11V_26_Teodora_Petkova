package classshift.model;

import java.util.Objects;

public class Student {
    private String schoolEmail;
    private SchoolClass schoolClass;

    public Student(String schoolEmail, SchoolClass schoolClass) {
        Objects.requireNonNull(schoolEmail, "schoolEmail");
        Objects.requireNonNull(schoolClass, "schoolClass");
        if (!schoolEmail.matches("[^\\s@]+@[^\\s@]+")) {
            throw new IllegalArgumentException("Invalid school email address");
        }
        this.schoolEmail = schoolEmail;
        this.schoolClass = schoolClass;
    }

    public String getSchoolEmail() {
        return schoolEmail;
    }

    public SchoolClass getSchoolClass() {
        return schoolClass;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Student)) {
            return false;
        }
        Student other = (Student) obj;
        return schoolEmail.equals(other.schoolEmail);
    }

    @Override
    public int hashCode() {
        return schoolEmail.hashCode();
    }

    @Override
    public String toString() {
        return "Student[schoolEmail=" + schoolEmail
                + ", schoolClass=" + schoolClass + "]";
    }
}
