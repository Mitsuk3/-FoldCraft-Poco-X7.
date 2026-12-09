# V0.16 — botão de sincronização na sala de espera

- Anfitrião pode autorizar o compartilhamento na criação da sala P2P ou tocar em Disponibilizar Minecraft, Forge e mods. Analisa a versão selecionada e envia apenas JARs ativos (raiz de mods), sem mundos, contas, senhas ou configurações.
- Convidado aprovado recebe botão Baixar Minecraft, Forge e mods automaticamente, antes de publicar o mundo. Um toque dispara verificação de instalações locais, download se necessário, instalação isolada e marcação de pronto após conferência. Ao entrar, confere novamente se o pacote estiver disponível.
- Relay HTTPS Cloudflare, limitado a 96 MiB por pacote, 256 MiB de capacidade reservada e 6 h de disponibilidade. Dados temporários removidos na expiração ou encerramento P2P. Não usa armazenamento novo pago. Se exceder limite, informa falha. Não é transferência direta; depende da internet.
- Nesta revisão, anfitrião precisa estar em Forge 1.15.2 (31.x). Convidado pode vir de 1.7.10 ou outra versão. A publicação é consentida: opção na criação desmarcada por padrão. Para pacotes maiores ou outras versões, ampliação pendente. Não altera o transporte de jogo, versões e mundos existentes.
- Verificação de SHA-256 do ZIP e dos JARs, e da instalação antes de marcar pronto; integridade não garante que um mod seja confiável. Teste real entre celulares pendente.
