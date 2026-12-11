# Astra V0.33 — monitor, diagnóstico e Host Migration experimental

- Smart Controls: detecção por nome de JAR JoJo/JCraft e sugestão de layout existente; não mapeia habilidades.
- Mod Doctor: leitura TOML e dependências obrigatórias declaradas (cliente), sem resolução de intervalos de versões ou bibliotecas embutidas.
- Live Monitor: CPU do processo (100% por núcleo) e pior intervalo entre quadros apresentados, número acima de 50 ms. GPU e ping do jogo não medidos.
- Host Migration: oferta e aceite de administração da sala Cloud, preservando endereço e pacote completo. Não transfere conta Cloud, máquina, mundo ou servidor P2P. Não migra automaticamente após queda.
- Relay e migração dependem da implantação do Worker; sem validação em produção. Replay vídeo/câmera livre, Friends online, interpolação real e Proximity Voice ainda pendentes. Recursos anteriores preservados no código.
