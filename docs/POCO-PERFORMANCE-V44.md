# Astra Launcher V0.44 — resolução automática

- Novo modo "Resolução automática", ligado por padrão. O Astra mede a área real do jogo na tela (já sem o recorte da câmera e as barras do sistema, na orientação atual) e escolhe a resolução de renderização com a mesma proporção.
- A altura escolhida faz a escala automática de interface do Minecraft dar um número inteiro e deixa pelo menos 270 pixels de interface na vertical. No POCO X7 em tela cheia (2712x1220), o jogo passa a rodar em 2660x1196 com interface 4x (665x299), em vez de 2712x1220 com interface 5x (542x244), em que telas altas de mods ficavam cortadas.
- Largura e altura saem múltiplas da escala de interface, e o toque continua sendo projetado da área visível para o framebuffer, então o clique cai no mesmo slot que aparece na tela.
- O teto continua sendo a escala da janela; Smart FPS e Thermal Control ainda podem baixar a resolução, mas cada nova altura também passa pelo ajuste. Com o inventário ou qualquer tela do jogo aberta, a resolução não muda; a mudança espera a tela fechar.
- No modo automático o "deslocamento do cursor" manual é ignorado, porque o toque já é convertido direto para o framebuffer.
- Astra Tools > Resolução mostra tela física, janela, barras, recorte, área do jogo, renderização e escala de interface, e permite trocar para "Automática com interface menor" (mínimo de 320 pixels de interface) ou para escala manual (100%, 85%, 75%, 66% ou 50%). A resolução forçada do menu do jogo continua tendo prioridade.
- Inclui a melhoria de download de mods da 0.43 (mesmo pacote do app).
- Corrige o build do CI para voltar a gerar a variante assinada com a chave de debug do repositório, a mesma das versões anteriores.
- Testes: AutoResolutionTest cobre várias telas e escalas fora do Android. Não foi testado num aparelho físico; o clique em telas de mods precisa ser conferido no celular.
- Version code 1383.
