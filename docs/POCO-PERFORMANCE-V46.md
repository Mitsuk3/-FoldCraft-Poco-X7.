# Astra Launcher V0.46 — pacote de mods de até 900 MB, para qualquer versão

- "Disponibilizar mods" aceita até 900 MB (antes 96 MB) e até 1000 mods.
- Funciona com qualquer versão do Minecraft que tenha Forge, NeoForge, Fabric, Quilt, Cleanroom, Legacy Fabric ou LiteLoader. O convidado precisa ter instalada a mesma versão do Minecraft com o mesmo carregador e a mesma versão do carregador; o app não baixa nem troca a versão do jogo.
- Pacotes de anfitriões na 0.45 (só Forge 1.15.2) continuam funcionando no convidado com a 0.46, e o pacote de Forge 1.15.2 feito na 0.46 continua legível pela 0.45.
- Mantém o envio e o download em paralelo da 0.45 e o download só dos mods que faltam.

## O serviço da sala precisa ser atualizado

O limite de 96 MB e a regra de "só Forge 1.15.2" também ficam no serviço da sala (`server/lobby/lobby.js`, Worker `mitsuk3-foldcraft-lobby` na Cloudflare). Até ele ser atualizado, a 0.46 avisa que o serviço ainda está na versão antiga quando o pacote passa de 96 MB ou não é Forge 1.15.2; pacotes menores de Forge 1.15.2 continuam indo normalmente.

Para atualizar: no painel da Cloudflare, abra Workers e Pages, o Worker `mitsuk3-foldcraft-lobby`, Editar código, substitua o conteúdo pelo `server/lobby/lobby.js` desta versão e clique em Implantar. O nome da classe (`LobbyDirectory`) e a ligação `LOBBIES` são os mesmos, então nada mais muda. Depois, `/health` mostra `packMaxBytes`.

Mudanças no serviço: limite de 900 MiB por sala, 2 GiB somados entre salas, até 1000 mods, manifesto de até 400 kB, qualquer versão do Minecraft e os carregadores acima. Os pedaços continuam em 512 KB guardados em base64 no Durable Object, então um pacote de 900 MB ocupa cerca de 1,2 GB enquanto existe (6 horas). No plano gratuito da Cloudflare, o armazenamento dos Durable Objects é limitado (5 GB na conta), por isso o total entre salas ficou em 2 GiB.

- Testes: compilação com stubs, validação de manifestos (Forge 1.15.2 antigo, Fabric 1.20.1, carregador desconhecido, limite de 900 MiB) e instalação parcial fora do Android; `node --check` no serviço. Não testado entre dois celulares nem no serviço publicado.
- Version code 1385.
