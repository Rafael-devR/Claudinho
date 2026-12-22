package dev.rafael.claudinho

import java.text.Normalizer
import java.util.Locale

/** Regras puras (sem Android), testáveis no computador. */

fun plain(s: String): String =
    Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").trim()

sealed interface Command {
    /** "salva esse aqui": guarda o que está na tela. */
    data class SaveScreen(val said: String) : Command
    /** "salva: comprar cabo": guarda só a frase. */
    data class SaveNote(val note: String) : Command
    data class LookScreen(val question: String) : Command
    data class Ask(val question: String) : Command
}

private val saveVerb = Regex("^(claudinho[, ]+)?(salva|salve|salvar|guarda|guarde|anota|anote|lembra|lembre)\\b")
private val screenRef = Regex("\\b(isso|isto|esse|essa|este|esta) ?(aqui|ai|tela)?\\b|\\b(a|da|na) tela\\b|\\baqui\\b")
private val lookRef = Regex("\\b(olha|olhe|ve|veja|le|leia|resume|resuma|explica|explique)\\b.*\\b(tela|isso|isto|aqui)\\b|\\bna (minha )?tela\\b")

fun parseCommand(text: String): Command {
    val raw = text.trim()
    val p = plain(raw)
    val save = saveVerb.find(p)
    if (save != null) {
        var rest = raw.substring(minOf(save.range.last + 1, raw.length)).trim(' ', ',', ':', '.', '-')
        rest = rest.replace(Regex("(?i)[, ]*claudinho[.!]?$"), "").trim(' ', ',')
        val restPlain = plain(rest).replace(Regex("^(que|de|do|da)\\s+"), "")
        val pointsAtScreen = rest.isEmpty() || (screenRef.containsMatchIn(restPlain) && restPlain.split(Regex("\\s+")).size <= 4)
        return if (pointsAtScreen) Command.SaveScreen(raw)
        else Command.SaveNote(rest.replace(Regex("(?i)^que\\s+"), ""))
    }
    return if (lookRef.containsMatchIn(p)) Command.LookScreen(raw) else Command.Ask(raw)
}

/** Conta simples resolvida no próprio app; null quando não é uma conta. */
fun solve(question: String): String? {
    var s = plain(question)
        .replace(Regex("^(claudinho[, ]+)?(quanto (e|eh|da|fica|que e)|calcula|calcule)\\s+"), "")
        .replace(Regex("[?=!]+$"), "").trim().trimEnd('.')
        .replace("por cento", "%")
        .replace("dividido por", "/")
        .replace(Regex("\\bvezes\\b"), "*")
        .replace(Regex("\\bmais\\b"), "+")
        .replace(Regex("\\bmenos\\b"), "-")
        .replace(Regex("(?<=\\d)\\s*x\\s*(?=\\d)"), "*")
        .replace("×", "*").replace("÷", "/")
    // 1.234,5 -> 1234.5
    s = s.replace(Regex("(?<=\\d)\\.(?=\\d{3}(\\D|$))"), "").replace(',', '.')
    s = s.replace(Regex("(\\d+(?:\\.\\d+)?)\\s*%\\s*de\\s*"), "($1/100)*").replace(" ", "")
    if (!s.matches(Regex("[0-9.+\\-*/()]+")) || !s.any { it in "+-*/" }) return null
    val value = runCatching { Parser(s).parse() }.getOrNull() ?: return null
    if (value.isNaN() || value.isInfinite()) return null
    return java.math.BigDecimal.valueOf(value).setScale(6, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString().replace('.', ',')
}

private class Parser(val s: String) {
    var i = 0
    var depth = 0
    fun parse(): Double { val v = sum(); require(i == s.length); return v }
    private fun sum(): Double {
        var v = product()
        while (i < s.length && (s[i] == '+' || s[i] == '-')) {
            if (s[i++] == '+') v += product() else v -= product()
        }
        return v
    }
    private fun product(): Double {
        var v = atom()
        while (i < s.length && (s[i] == '*' || s[i] == '/')) {
            if (s[i++] == '*') v *= atom() else v /= atom()
        }
        return v
    }
    private fun atom(): Double {
        require(++depth < 60)
        val v = when {
            s[i] == '-' -> { i++; -atom() }
            s[i] == '(' -> { i++; val x = sum(); require(s[i++] == ')'); x }
            else -> {
                val start = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                s.substring(start, i).toDouble()
            }
        }
        depth--
        return v
    }
}

private val sensitive = listOf(
    "bank", "banco", "nubank", "com.nu.", "itau", "bradesco", "santander", "caixa", "bancointer",
    "picpay", "mercadopago", "paypal", "c6bank", "sicoob", "sicredi", "pagbank", "pagseguro",
    "binance", "wallet", "walletnfcrel", "bitwarden", "lastpass", "1password", "keepass",
    "authenticator", "br.gov",
)

/** Apps que o Claudinho nunca lê. */
fun isSensitive(pkg: String): Boolean = sensitive.any { pkg.lowercase(Locale.ROOT).contains(it) }
