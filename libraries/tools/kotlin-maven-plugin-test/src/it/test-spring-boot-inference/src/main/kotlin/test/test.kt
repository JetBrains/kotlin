package test

import org.springframework.stereotype.Component
import javax.persistence.Entity

@Component
class MyComponent

@Entity
class MyEntity(val name: String)

class ClosedClass
