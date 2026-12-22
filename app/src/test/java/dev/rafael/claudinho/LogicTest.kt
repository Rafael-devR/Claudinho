package dev.rafael.claudinho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun contas() {
        assertEquals("12", solve("quanto é 15% de 80?"))
        assertEquals("12", solve("quanto é 15 por cento de 80"))
        assertEquals("14", solve("2 + 3 x 4"))
        assertEquals("2,5", solve("10 dividido por 4"))
        assertEquals("1235,5", solve("1.234,5 mais 1"))
        assertNull(solve("qual a capital do Peru?"))
        assertNull(solve("1/0"))
        assertNull(solve("2024"))
    }

    @Test fun comandos() {
        assertTrue(parseCommand("Salva esse aqui, Claudinho") is Command.SaveScreen)
        assertTrue(parseCommand("Claudinho, guarda isso") is Command.SaveScreen)
        assertEquals(Command.SaveNote("comprar cabo usb"), parseCommand("salva: comprar cabo usb"))
        assertEquals(Command.SaveNote("pagar o aluguel sexta"), parseCommand("Lembra que pagar o aluguel sexta"))
        assertTrue(parseCommand("olha minha tela") is Command.LookScreen)
        assertTrue(parseCommand("o que eu salvei ontem?") is Command.Ask)
    }

    @Test fun bancos() {
        assertTrue(isSensitive("com.nu.production"))
        assertTrue(!isSensitive("com.whatsapp"))
    }
}
