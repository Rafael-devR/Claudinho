# Claudinho

Mascote assistente flutuante para Android (11+), ligado ao Claude Code.

## Instalar
1. GitHub → **Actions** → último "APK" verde → baixe `claudinho-apk`, extraia e instale.
2. Abra o app. Com root: **configurar tudo com root**. Sem root: passos 1 a 3.
3. Toque em **LIGAR o Claudinho**.

## Cérebro (perguntas)
Salvar e contas funcionam sem isto. Para perguntas, no Linux onde o `claude` já está logado (Termux ou chroot):

    git clone https://github.com/Rafael-devR/Claudinho   # ou copie a pasta server/
    cd Claudinho/server
    python claudinho_server.py codigo                    # cole o código do passo 4 do app

Depois é só `python claudinho_server.py`. Para outro modelo: `CLAUDINHO_MODEL=sonnet`.
Cada pergunta consome o limite de uso do seu plano.

## Usar
- Toque na carinha: abre o card e o microfone.
- "salva esse aqui": guarda print + texto da tela. "salva: comprar cabo": guarda a frase.
- "olha minha tela …": o texto da tela vai para o Claude.
- Arraste para fora da borda: fica só um olhinho. Há também um botão nos atalhos rápidos (adicione em "editar atalhos").
- Reconhecimento de voz: é o do próprio Android.

## Privacidade
Os salvos ficam só no app. A tela só é lida quando você pede; campos de senha e apps de banco conhecidos são ignorados (a lista não é completa).
As perguntas levam ao Claude algumas anotações salvas (texto) para ele poder responder.
`debug.keystore` é uma chave de teste, só para instalar atualizações por cima. Não publique o app com ela.
