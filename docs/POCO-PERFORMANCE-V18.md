# V0.18 — canal independente de atualizações JoJo

- Consulta em abertura/retorno e a cada 2 minutos com o Fold em primeiro plano, para a instalação selecionada Forge 1.15.2 que já contém jojomod.
- Publicações independentes de APK: tags jojo-v17.08, jojo-v17.09 etc. Asset JoJoBizarreSurvival_1.15.2_V17.08_IA_Missoes_Agarrar.jar (nome da versão deve coincidir com tag e META-INF/mods.toml). Release pública, não draft/prerelease, digest SHA-256 disponibilizado pelo GitHub.
- O usuário confirma o download; versão, modId, tamanho e hash conferidos; backup fora de mods, troca atômica no mesmo caminho. Não altera mundos e configs. Recusa duplicatas e downgrade, não atualiza durante o jogo, bloqueia iniciar jogo durante instalação.
- Publicação inicial: https://github.com/Mitsuk3/-FoldCraft-Poco-X7./releases/new?tag=jojo-v17.08 . Anexar o JAR V17.08 com 46747723 bytes e SHA-256 c82a1e6eeed21d53ec6299f51fdc4efbbfad5875a4f5e960defc399218c8abb2. A publicação do arquivo é necessária e ainda não foi realizada por este commit. Não marcar como release mais recente do launcher.
- Cada JAR posterior precisa ser publicado no mesmo canal; nenhuma recompilação de APK é necessária para releases de mod. Sem push em segundo plano, sem instalação silenciosa; apenas catálogo de origem controlada. A integridade não prova segurança absoluta de um mod. Caso o sistema de arquivos não suporte troca atômica, a atualização é recusada.
- Validação Android real pendente. Mantém funções anteriores do launcher, incluindo multiplayer e adaptação de tela.
