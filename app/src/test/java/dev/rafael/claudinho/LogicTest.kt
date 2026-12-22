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

    @Test fun agir() {
        assertTrue(parseCommand("Abre o YouTube") is Command.Act)
        assertTrue(parseCommand("me explica o que é fotossíntese") is Command.Ask)
        assertTrue(isRisky("Enviar") && isRisky("Comprar agora") && isRisky("Send message") && isRisky("") && isRisky("OK"))
        assertTrue(!isRisky("Pesquisar") && !isRisky("Abrir menu") && !isRisky("Desligar"))
        assertTrue(isOffLimits("com.android.settings") && isOffLimits("com.google.android.permissioncontroller") && isOffLimits("com.nu.production"))
        assertTrue(!isOffLimits("com.google.android.youtube"))
    }

    @Test fun telaMudou() {
        assertTrue(similarity("Mensagens 10:41 Ana Bruno", "Mensagens 10:42 Ana Bruno") == 1f)
        assertTrue(similarity("Mensagens Ana Bruno Carla", "Receita de bolo de cenoura") < 0.2f)
        assertTrue(similarity("", "") == 1f)
    }

    @Test fun nomeDoApp() {
        val names = listOf("YouTube Music", "YouTube", "Câmera", "WhatsApp")
        assertEquals("YouTube", matchApp("o youtube", names))
        assertEquals("Câmera", matchApp("camera", names))
        assertNull(matchApp("Spotify", names))
        assertNull(matchApp("", names))
    }

    @Test fun markdown() {
        assertEquals(
            listOf(Block.Title("Oi"), Block.Item("•", "um"), Block.Item("2.", "dois"), Block.Plain("a\nb"), Block.Code("x = 1")),
            blocks("# Oi\n- um\n2. dois\n\na\nb\n```py\nx = 1"),
        )
    }
}
