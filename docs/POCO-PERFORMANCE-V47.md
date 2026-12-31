# Astra Launcher V0.47 — envio e download de mods mais rápidos, com tela nova

- Tela nova de progresso no visual roxo do Astra, para "Disponibilizar mods" e para a sincronização do convidado: etapa atual (conferindo, montando, enviando, baixando, instalando), barra, MB feitos de MB total, velocidade em MB/s, tempo restante e botão Cancelar. Cancelar no convidado não troca nenhum mod.
- Os pedaços vão em binário, de 1 MB, em vez de texto base64 de 512 KB: cerca de 25% menos dados e metade dos pedidos.
- 6 pedaços ao mesmo tempo (antes 4).
- O anfitrião guarda a conferência de cada mod (SHA-256 e CRC por caminho, tamanho e data) e não relê os mods que não mudaram; a segunda leitura completa do pacote saiu, porque o próprio zip já confere o CRC de cada mod.
- O serviço não regrava a sala nem a lista de voz a cada pedaço, e a limpeza de pacotes velhos roda no máximo a cada 30 s (antes varria a tabela de pedaços em todo pedido, o que deixava o envio cada vez mais lento).

## Compatibilidade

- Os dois celulares precisam estar na 0.47 para o pacote novo. Um convidado na 0.46 vê "pacote incompatível" em pacotes feitos na 0.47.
- O convidado na 0.47 continua baixando pacotes feitos na 0.45 e na 0.46.
- Enquanto o serviço da sala não for atualizado, a 0.47 continua enviando no formato antigo (base64, 512 KB), só que com a tela nova e sem a releitura.

## O serviço da sala precisa ser atualizado

Publique o `server/lobby/lobby.js` desta versão no Worker `mitsuk3-foldcraft-lobby` (mesma classe `LobbyDirectory`, mesma ligação `LOBBIES`, `compatibility_date` 2025-06-01). Depois, `/health` mostra `packBinary:true`. Operações novas: `pack-put-bin` (corpo binário, cabeçalho `X-Astra-Part`) e `pack-get-bin` (resposta binária, serve também pacotes antigos).

- Testes: compilação com stubs; serviço simulado em Node com SQLite (pacote binário e antigo, ida e volta, tamanho errado recusado); cliente Java real contra o serviço simulado por HTTP (envio, download em paralelo e cancelamento); leitura limitada até 1 MB. Não testado num Android real nem entre dois celulares.
- Version code 1386.
