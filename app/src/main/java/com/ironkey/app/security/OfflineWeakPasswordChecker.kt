package com.ironkey.app.security

object OfflineWeakPasswordChecker {

    private val COMMON_LEAKED_PASSWORDS = setOf(
        "123456", "123456789", "12345678", "password", "qwerty", "111111", "1234567",
        "123123", "1234567890", "000000", "abc123", "password1", "iloveyou", "admin",
        "welcome", "monkey", "dragon", "master", "qwerty123", "1q2w3e4r", "passw0rd",
        "ciao", "ciao123", "cambiami", "juventus", "milan", "inter", "napoli", "roma",
        "italia", "italia1", "andrea", "marco", "giuseppe", "francesco", "alessandro",
        "antonio", "luca", "matteo", "lorenzo", "simone", "federico", "davide",
        "chiara", "giulia", "sara", "martina", "francesca", "elena", "anna", "laura",
        "12345", "1234", "654321", "112233", "7777777", "88888888", "999999999",
        "asdfghjkl", "zxcvbnm", "qazwsx", "letmein", "trustno1", "sunshine", "princess",
        "football", "baseball", "superman", "batman", "starwars", "pokemon", "naruto"
    )

    fun evaluate(password: String): String? {
        if (password.isBlank()) return null
        val lower = password.trim().lowercase()
        if (lower in COMMON_LEAKED_PASSWORDS) {
            return "Presente negli elenchi offline delle password piu violate"
        }
        if (lower.length < 8) {
            return "Troppo corta (meno di 8 caratteri)"
        }
        if (lower.all { it.isDigit() }) {
            return "Solo numeri: facilmente violabile"
        }
        if (lower.toSet().size <= 3) {
            return "Troppi caratteri ripetuti"
        }
        return null
    }
}
