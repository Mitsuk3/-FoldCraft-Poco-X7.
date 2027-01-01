# Astra Launcher V0.50 — segunda tela consertada e conexão por QR code

## O que travava a segunda tela

- O servidor da página tinha só 3 atendentes, e cada um esperava até 4 segundos por uma conexão parada. O Chrome abre várias conexões de uma vez sem mandar nada nelas, então a página ficava carregando: no teste, com 6 conexões paradas, ela demorava 8 segundos para abrir, e os dados a cada meio segundo entravam na mesma fila. Agora cada conexão tem a sua vez (até 32) e a página abre na hora mesmo com 10 conexões paradas.
- O servidor ficava preso ao endereço do Wi-Fi da hora em que era ligado. Se o celular trocasse de rede, ou estivesse como roteador com outro nome de interface, o link mostrado não respondia. Agora ele escuta em todas as redes locais do celular (Wi-Fi, roteador, cabo USB) e só recusa quem não é da rede local.
- O pedido do radar vindo do jogo esperava a linha da tela do launcher, e o mod desiste em 1 segundo. Agora o launcher responde na hora.

## QR code

- Engrenagem ⚙ ao lado do MIC > Segunda tela (radar) > Ligar. Aparece um QR code: no outro celular ou tablet, abra a câmera e aponte. O link abre no navegador.
- Se a câmera não abrir, o link aparece embaixo em letras grandes para digitar, e o botão Copiar link continua lá. A porta agora é fixa (47800) quando está livre, então o link é mais curto.
- Se o celular estiver em duas redes (Wi-Fi e roteador, por exemplo), tem um botão para trocar o QR para a outra rede.

## O que falta, na própria tela

A tela do QR mostra, a cada segundo:

- se a página está no ar (o celular testa o próprio link);
- se algum aparelho abriu a página e de qual endereço;
- se o jogo está mandando dados, ou se falta instalar o Astra Sentidos 1.1 (tem botão para instalar), ou se é preciso entrar num mundo ou abrir o jogo de novo.

Se o outro aparelho não abrir a página: ele precisa estar no mesmo Wi-Fi, não nos dados móveis. Redes de visitante e alguns roteadores bloqueiam um aparelho de ver o outro; nesse caso, ligue o roteador do celular do jogo e conecte o outro nele.

- Testes: servidor da segunda tela sem Android (página com 10 conexões paradas, link errado, só rede local, teste do próprio link, dados do jogo), QR code gerado e lido por um leitor de QR em links de vários tamanhos. Não testado num Android real.
- Version code 1389.
