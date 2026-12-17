// LANGUAGE: +ContextParameters
// IGNORE_DECLARATION_RETURN_TYPE: KT-78430
interface Logger {
    fun log(message: String)
}

interface AuthService {
    fun getCurrentUserId(): String
}

interface UserManager {
    fun setCurrentUserId(value: String)
}

class InvalidClass(context(logger: Logger)) { fun log(message: String) { logger.log(message) } }

var userId: String
    context(auth: AuthService)
    get() = auth.getCurrentUserId()
    context(userManager: UserManager)
    set(value) { userManager.setCurrentUserId(value) }
