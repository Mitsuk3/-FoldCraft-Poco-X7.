# Astra Launcher V0.48 — vibração por evento, skin pela foto e comandos de voz

## Vibração por evento (precisa do mod Astra Sentidos)

- O celular vibra diferente ao levar dano (mais forte quanto maior o dano), ao acertar um golpe, quando um monstro chega a até 5 blocos atrás de você e ao morrer.
- O jogo não avisa o launcher sozinho, por isso vem junto o mod **Astra Sentidos** (`mods/astra-sentidos`, 9 KB). Para instalar: no jogo, engrenagem ⚙ ao lado do MIC > Vibração do jogo > Instalar o mod Astra Sentidos, e abrir o jogo de novo.
- Funciona com Forge 1.15 e 1.16 (o JoJo 1.15.2 incluso). Fica só no seu celular: não entra no pacote da sala e a sincronização não apaga. Fora do Astra, o mod não faz nada.
- Na mesma tela: ligar/desligar, força (fraca, média, forte), escolher em quais eventos vibrar e testar.

## Skin pela foto

- Contas > skin da conta offline > **Criar skin pela foto**: tirar uma foto do rosto ou escolher da galeria.
- O Astra pega as cores da pele, do cabelo, dos olhos e da roupa e monta uma skin 64x64 (modelo clássico). Tudo no celular; a foto não é enviada. É uma skin com as suas cores, não um retrato.
- A câmera só abre quando você toca em Tirar foto, pelo app de câmera do Android, sem pedir permissão de câmera ao launcher.

## Comandos de voz

- Segure o MIC (ou F9) e fale: "abrir inventário", "invocar Stand", "usar habilidade", "pular", "agachar", "soltar item", "mudar câmera", "abrir chat", "trocar de mão", "pausar" e "item 1" a "item 9".
- As teclas vêm do options.txt da instalação, então seguem o que você mudou no jogo. A tecla do Stand e da habilidade é procurada entre as teclas dos mods ("stand", "ability").
- Usa o reconhecimento de voz do próprio Android no aparelho, como o MIC já fazia; sem rede, a não ser que você tenha liberado na engrenagem. Pode desligar os comandos e ver a lista na engrenagem.

## Também nesta versão

- A leitura do cache de mods da 0.47 não usa mais `readAllBytes` (regra de compatibilidade do Poco).

- Testes: comandos de voz (11 checagens), montagem da skin com foto de teste, mod Astra Sentidos com um Minecraft falso e um servidor local falso (dano, golpe, mob atrás, morte), sincronização mantendo o Astra Sentidos. Não testado num Android real nem no Minecraft de verdade.
- Version code 1387.
