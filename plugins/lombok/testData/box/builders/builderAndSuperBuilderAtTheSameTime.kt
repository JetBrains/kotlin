// IGNORE_BACKEND: JVM
// ISSUE: KT-92340

// FILE: Base.java
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@NoArgsConstructor
public class Base {
    @Getter
    private String createdBy;
}

// FILE: Entity.java
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@NoArgsConstructor
public class Entity extends Base {
    @Getter
    private String name;

    @Builder
    public Entity(String name, int unused) {
        this.name = name;
    }
}

// FILE: main.kt

fun box(): String {
    val x = Entity.builder().createdBy("O").name("K").build()
    return x.createdBy + x.name
}
