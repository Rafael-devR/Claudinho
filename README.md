# Claudinho

Mascote e agente flutuantes para Android (11+), ligados ao Claude Code.

O **mascote** e o **agente** ligam e desligam separados:

- **Mascote**: flutua sem caixa nem fundo. Toque para conversar, segure para fazer carinho, arraste para mover e leve até a borda para ele só espiar.
- **Agente**: acompanha a tela com o Claude Code e fala quando tem algo útil. Se você deixar, também abre apps, toca e escreve por você.

## Instalar
1. GitHub → **Actions** → último "APK" verde → baixe `claudinho-apk`, extraia e instale (entra por cima da versão 1.0).
2. Abra o app e vá em **Conexão**. Com root: **Tenho root: configurar tudo**. Sem root: passos 1 a 3.

## Cérebro (Claude Code)
Salvar e contas funcionam sem isto. Para o resto, no Linux onde o `claude` já está logado (Termux ou chroot):

    git clone https://github.com/Rafael-devr/Claudinho   # ou copie a pasta server/
    cd Claudinho/server
    python claudinho_server.py codigo                    # cole o código copiado em Conexão

Depois é só `python claudinho_server.py`. Quem vem da 1.0 precisa atualizar a pasta `server/` também.

| Variável | Para quê | Padrão |
|---|---|---|
| `CLAUDINHO_MODEL` | modelo da conversa | `haiku` |
| `CLAUDINHO_AGENT_MODEL` | modelo do agente | o da conversa |

**Mascote que segue o Claude Code:** rode uma vez `python claudinho_server.py ganchos`. Ele pensa, digita e comemora junto com as suas sessões no terminal e avisa quando uma termina ou precisa de você. Para tirar: `sem-ganchos`.

## Usar
- "salva esse aqui": guarda print + texto da tela. "salva: comprar cabo": guarda a frase.
- "olha minha tela…": a tela vai para o Claude.
- "abre o YouTube", ou o botão **Executar**: o agente faz (ligue antes **Agente → Pode tocar na tela**).
- Nos atalhos rápidos há dois botões: Claudinho e Agente (adicione em "editar atalhos").

## Como o mascote se mexe
Nada é vídeo nem quadro gravado. O que está acontecendo (pensando, processando, executando, olhando, descansando…) define a postura; uma rede neural pequena, no próprio celular, escolhe os gestos e o jeito de fazer cada um; molas e ruído dão o movimento. Ela aprende com você: carinho reforça o último gesto, empurrar para fora da tela enfraquece.

## Privacidade
- Com o **agente ligado**, o texto e a imagem da tela vão para o Claude, pela sua conta, sempre que a tela muda. Desligado, a tela só é lida quando você pede.
- Campos de senha e apps de banco conhecidos são ignorados. **A lista não é completa.**
- Ao executar, ele não entra em bancos, ajustes, loja, Termux nem telas de permissão, e pergunta antes de tocar em enviar, comprar, apagar e parecidos. Ele reconhece esses botões pelo nome, então acompanhe o que ele faz: **Parar** fica sempre à vista.
- Cada olhada e cada passo gastam o limite do seu plano. O agente pausa sozinho em 85% da janela de 5 horas.
- Conversas e salvos ficam só no app. As perguntas levam algumas anotações salvas para o Claude poder responder.
- `debug.keystore` é uma chave de teste, só para instalar atualizações por cima. Não publique o app com ela.

## Desenvolver
    gradle testDebugUnitTest assembleRelease   # as telas desenhadas ficam em app/build/previews
    python -m unittest discover -s server
