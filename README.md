# Mini Platform Adventure

Trabalho de Programacao III - Eduardo Henrique Marques Ferreira  
Aluno: Pedro de Souza Oliveira

## Descricao
Jogo 2D de plataforma para Android (Kotlin), inspirado no classico estilo Mario.

O jogador controla um personagem que precisa correr, pular obstaculos, coletar moedas e evitar inimigos ate chegar na bandeira de chegada.

## Funcionalidades
- 3 fases com dificuldade progressiva
- Sistema de vidas (3 vidas)
- Pontuacao (moedas e inimigos derrotados)
- Inimigos com patrulha
- Obstaculos e buracos
- Tela inicial com selecao de fase e recorde salvo
- Controle por toque (botoes na tela)
- Controle opcional por inclinacao usando acelerometro do celular
- Vibracao ao tomar dano
- Sons simples durante o jogo

## Recursos do equipamento utilizados
- Acelerometro: controle por inclinacao (opcional)
- Vibracao: feedback ao sofrer dano
- Audio do dispositivo (ToneGenerator): efeitos sonoros simples

## Como abrir e executar
1. Abra a pasta do projeto no Android Studio.
2. Aguarde o Gradle sincronizar.
3. Execute em um emulador ou dispositivo Android (minSdk 24).

## Estrutura principal
- `app/src/main/java/com/pedro/miniplatformadventure/MainActivity.kt`: menu inicial e configuracoes
- `app/src/main/java/com/pedro/miniplatformadventure/GameActivity.kt`: activity do jogo e leitura do acelerometro
- `app/src/main/java/com/pedro/miniplatformadventure/GameView.kt`: loop do jogo, fases, fisica, desenho e controles
