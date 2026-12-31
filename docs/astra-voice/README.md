# Astra Voice API v1 — Android ↔ Minecraft Java

## Controle e privacidade

- Durante uma sessão de Minecraft, segure MIC ou F9 (padrão) e solte para publicar o resultado. A engrenagem configura tecla, canto, visibilidade e permissão de processamento em rede.
- A primeira utilização pode solicitar RECORD_AUDIO; após conceder, pressione novamente.
- O reconhecimento utiliza pt-BR. O serviço Android on-device é preferido (API 31+); sua existência não garante que o pacote pt-BR esteja instalado. Se não houver serviço offline, a rede só poderá ser usada mediante autorização na interface. Se o serviço offline retornar erro de idioma, nenhum fallback silencioso ocorre.
- O Android pode encerrar o reconhecimento antecipadamente por detecção de silêncio. O resultado só é publicado ao soltar; o limite de segurança é 15 s. Não há microfone acionável pela API de mods. Em perda de foco/pausa, a captura é cancelada.
- Sem histórico de gravações, armazenamento de transcrição em disco ou transmissão pelo launcher. Um mod autorizado a ler a API pode, por conta própria, armazenar ou compartilhar o texto; instale somente mods confiáveis.
- O serviço de voz do sistema Android precisa estar disponível; não é necessário instalar um aplicativo auxiliar especificamente para o launcher. Nenhum modelo STT/TTS de terceiros é empacotado nesta versão.

## Transporte

O launcher inicia um servidor TCP exclusivo da sessão em 127.0.0.1, porta efêmera, e define ASTRA_VOICE_PORT e ASTRA_VOICE_TOKEN antes de iniciar a JVM. O token aleatório não deve ser registrado em log nem transmitido a servidores. Todos os mods locais da JVM compartilham essa capacidade. Não é uma API para servidores multiplayer.

Uma conexão por chamada: enviar um inteiro de 32 bits big-endian com tamanho (1–16384), depois JSON UTF-8. A resposta usa a mesma moldura e é limitada a aproximadamente 2,8 MB com áudio. Exemplo: {"token":"<token local>","op":"status"}. Usar timeout, fechar o socket e executar fora da thread de renderização/tick. Sem polling constante em repouso; consulte durante uma interação ativa (a cada 250–500 ms) e use backoff em erros. API ausente em outros launchers: desabilitar recurso.

| op | Campos adicionais | Resultado |
|---|---|---|
| status | nenhum | version, state, sequence, language, offlineAvailable, networkAllowed, tts, error |
| latest | nenhum | sequence, text, state, error |
| voices | nenhum | voices: lista id, locale, network |
| synthesize | text (1–400 caracteres), voice opcional, rate e pitch (0.5–2.0) | id, state |
| audio | id | state, error, format=wav e data=base64 quando pronto |
| haptic | kind (hurt, hit, behind, death), amount opcional (0–100) | ok; vibra o celular se a vibração do jogo estiver ligada (usado pelo mod Astra Sentidos) |
| telemetry | data: {x, y, z, yaw, hp, max, e: [[dx, dz, "m"/"p"/"a"], …]} | want: se a segunda tela está aberta (o mod manda a cada 0,45 s quando sim, a cada 2 s quando não) |

Verifique ok em toda resposta. Uma transcrição nova incrementa sequence; registre o último valor para não repetir. Resultado anterior continua disponível durante uma nova captura. Erros comuns: tts_initializing (repetir após breve espera), voice_unavailable, tts_busy, offline_unavailable, not_foreground, unknown_job, unsupported_audio_format. O motor TTS é inicializado apenas sob demanda; uma síntese por vez, máximo 2 MiB por arquivo e timeout 20 s. Uma nova síntese substitui a anterior. A voz padrão é escolhida entre as pt-BR disponíveis, e apenas vozes que não exigem rede são aceitas por padrão. Pitch altera a altura da voz; emoções específicas dependem do motor.

## Exemplo Java 8 sem dependência Android

Veja AstraVoiceClient.java neste diretório. O cliente usa JSON bruto; use a biblioteca JSON de seu mod para montar os pedidos e interpretar a resposta, sem colocar a credencial em logs.

## Reprodução espacial

Depois que audio retornar ready, decodifique data com java.util.Base64. O arquivo WAV precisa ser decodificado em PCM usando um leitor WAV compatível; valide formato, canais, taxa e tamanho. Para áudio posicional, converta estéreo para mono se necessário. No cliente Minecraft, crie um buffer OpenAL e fonte vinculada às coordenadas do NPC/entidade, atualize sua posição e libere fonte/buffer ao finalizar. Execute operações OpenAL na thread/contexto de áudio apropriado à versão do jogo; não crie um segundo contexto OpenAL concorrente. O launcher não injeta um player de NPC: o mod fornece as coordenadas, a lógica e a adaptação ao engine de áudio. Som local não é sincronizado automaticamente com outros jogadores.

## Verificação

Build do repositório: ./gradlew assemblefordebug -Darch=arm64 --no-daemon. A variante fordebug tem applicationIdSuffix .debug e usa a chave de teste existente. Para atualização sobre uma instalação release, é necessário utilizar a mesma assinatura da versão original.

Testes necessários no Poco X7: negar/conceder permissão, segurar/soltar/cancelar, silenciar, alternar foco, sessão em modo avião com idioma instalado, seleção de voz/velocidade/pitch, reprodução WAV mono posicional em mod de teste, mod sem launcher, rejeição de token inválido, duas solicitações concorrentes, memória/FPS/bateria e compatibilidade de layouts anteriores. Não confundir implementação em código ou build CI com validação em dispositivo real.
