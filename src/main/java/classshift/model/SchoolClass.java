package classshift.model;

public class SchoolClass {
    private String id;
    private String name;

    public SchoolClass(String id, String name) {
        EntityId.validate(id);
        if (name.isBlank()) {
            throw new IllegalArgumentException("School class name must not be blank");
        }
        this.id = id;
        this.name = name;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof SchoolClass)) {
            return false;
        }
        SchoolClass other = (SchoolClass) obj;
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "SchoolClass[id=" + id + ", name=" + name + "]";
    }
}
