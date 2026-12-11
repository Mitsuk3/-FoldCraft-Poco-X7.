# Astra Voice V1.1 — chat de voz do host (planejado)

Este documento registra os requisitos e o estado da implementação parcial.

- Chat de voz independente de STT/TTS, para participantes convidados da mesma sala do launcher (P2P e Cloud), sem depender de mod Minecraft.
- Desativado por padrão. Cada participante habilita explicitamente o recurso e concede RECORD_AUDIO. Push-to-talk com botão touch separado e tecla configurável; não manter microfone ativo quando solto, em pausa ou fora da sala.
- Integrar com o transporte e autenticação de sessão já existentes. O código de cinco dígitos é para descoberta da sala, não uma chave criptográfica; usar credenciais de sessão imprevisíveis e proteção de transporte. Não expor endereços ou áudio publicamente; não aceitar áudio de participantes não autorizados.
- Propor Opus mono, frames de 20 ms, bitrate adaptativo, buffer de jitter limitado, supressão de eco quando disponível, controle de volume por participante, mute, indicador de fala, bloqueio e saída imediata. Sem gravação, sem histórico de áudio, sem escuta permanente.
- Arbitragem de microfone com Astra Voice STT: nunca capturar simultaneamente, avisar usuário quando ocupado. Não reproduzir a própria captura. Não misturar fluxo de voz com pacotes do jogo sem isolamento e limites.
- Host Cloud persistente quando aplicável: áudio funciona entre participantes remanescentes autorizados; verificar o transporte real do host, sem inventar suporte.
- Validar em dois aparelhos ARM64 em rede local, rede móvel e Cloud; medir latência, perda, FPS, RAM, bateria, reconexão, permissões, mute e cancelamento. Preservar todos os recursos anteriores.
- Entrega: APK ARM64 compilado e assinado; distinguir build de validação real. Prioridade inicial: resolver build V1.0.

## Filtro de isolamento vocal (requisito V1.1)

- Processar áudio no dispositivo antes da transmissão: cancelamento de eco acústico com referência da reprodução, redução de ruído RNNoise (ARM64/NDK, sujeita a benchmark), detecção de atividade vocal (VAD), normalização suave de ganho e codificação Opus. Evitar aplicar supressores redundantes simultaneamente.
- Priorizar fala inteligível, atenuando ventiladores, vento, trânsito, teclado, toques e áudio do jogo; silenciar frames sem fala com margem de início/fim para não cortar sílabas. Não prometer isolamento perfeito de outras pessoas falando ou ruídos sobrepostos à fala.
- Oferecer níveis desligado, equilibrado (padrão) e forte; fallback para NoiseSuppressor/AcousticEchoCanceler do Android quando disponíveis, sinalizando a indisponibilidade de qualquer efeito. Nenhum processamento remoto de áudio para filtragem.
- Ativar a cadeia somente durante push-to-talk; parar captura ao soltar ou perder foco, reutilizar buffers e evitar alocações por frame. Validar no Poco X7 com ventilador, som do Minecraft, música, conversas de fundo e voz baixa; medir inteligibilidade, latência adicional, CPU e bateria. Não declarar desempenho ou isolamento total antes dos testes.

## Implementação parcial — V1.1

HostVoiceCapture.kt inclui captura Android AudioRecord mono PCM16 a 16 kHz, quadros de 20 ms, cancelamento de eco e NoiseSuppressor de plataforma quando disponíveis, filtro passa-altas, gate adaptativo por energia com hangover, ganho suave, três modos, limite de 60 s por acionamento, cancelamento ao soltar/pausar/perder foco, e interface RoomAudioSink. AstraVoice integra botão HOST, tecla F10 configurável, arbitragem STT e menu de diagnóstico sem transmissão. A captura para chat normal recusa iniciar sem estado HostOK/GuestOK e sink autorizado. O teste local não envia áudio. Não há armazenamento de PCM.

O processamento é um fallback Android/DSP, **não RNNoise ou VAD neural**. RNNoise, Opus, recepção/mixagem, jitter, volume individual, mute/bloqueio remoto e adaptador de sala autenticado continuam pendentes. TerracottaAndroidAPI não expõe um canal de áudio ou credenciais/endereços autorizados dos participantes, e o VPN exclui o próprio pacote do launcher; não foi possível comprovar rota direta dos sockets do launcher. Não usar código curto como segredo nem abrir porta pública improvisada. O adaptador deverá estender o transporte real ou usar um relay autenticado, antes de ativar chat. A configuração padrão é desativada.

Testes unitários adicionados para bypass, atenuação de sinais fracos e hangover. Três cenários equivalentes executados isoladamente com Kotlin/JVM e sinais sintéticos: passaram. Isso não valida Android, microfone, NS/AEC, voz real, desempenho ou multiplayer. APK e testes Gradle permanecem sujeitos ao build CI.

## V1.2 — código integrado, build e validação pendentes

O CMake agora obtém RNNoise v0.1 e Opus v1.5.2 das fontes oficiais Xiph e compila bibliotecas JNI separadas; avisos de licença incluídos nos assets. Captura PCM16 mono 48 kHz/20 ms, RNNoise em dois quadros de 10 ms, probabilidade vocal aplicada ao gate, Android NS usado apenas quando a biblioteca neural não está disponível, AEC de plataforma quando disponível. Opus VOIP mono 24 kbit/s, DTX, buffers limitados. Receptor local com decodificador por membro autorizado, fila de até quatro pacotes, mixagem, volume e mute individual, sem gravação. O menu de participantes só recebe membros de um adaptador de sala autenticado. AstraVoice expõe hooks internos attachHostAudio/updateHostAudioMembers/receiveHostAudio; nenhum adaptador de P2P ou Cloud está conectado. Não confundir com chat multiplayer utilizável.

Teste Kotlin/JVM executado isoladamente na revisão V1.2, 4 verificações aprovadas: bypass PCM, atenuação de ruído fraco, hangover, roteamento de probabilidade neural SIMULADA. O código nativo RNNoise/Opus, o APK e a qualidade real no Poco X7 ainda não foram validados. A correção de resolução do AGP da V1.0 passou no build ARM64 anterior (run 48848632680), que não contém V1.2.

## V1.3 — transporte e validação parcial

Adicionados VoicePacketCipher e RoomVoiceLinks: UDP direto com AES-256-GCM, chave fresca distinta por direção, contexto de sessão autenticado, contador e rejeição de replay; cliente de relay Cloud sobre sessão TLS previamente autenticada, com identificação do remetente pelo servidor e verificação de autorização. Filas limitadas a quatro quadros. Esses módulos precisam de provisionamento de endpoints, chaves e credenciais pelo backend real da sala. Não há conexão automática com Terracotta, servidor Cloud implantado ou descoberta NAT comprovada; não ativar transmissão sem consentimento e autorização. Ao pausar, desativar chat ou encerrar a atividade, o transporte anexado é fechado e reprodução interrompida.

Verificações executadas nesta revisão: seis verificações Kotlin/JVM isoladas do algoritmo de framing (ida e volta, replay, adulteração, chave incorreta, sala incorreta, truncamento), todas aprovadas. Teste de referência em libopus 1.5.2 x86-64 instalada no ambiente local: 60 quadros sintéticos a 48 kHz mono, 2760 bytes/1,2 s (18,4 kbit/s médio), RMS decodificado 3481,4, recuperação de perda 960 amostras. Não é teste da biblioteca Android nem benchmark de voz humana. Foram adicionados testes automatizados de UDP loopback, RNNoise JNI, Opus JNI e volume/mute por participante; a execução desses testes no Android e a validação no Poco X7 estão pendentes. O build ARM64 da V1.1 já publicou artefato (run 48849297160), mas não contém V1.3.

## V1.4

- A captura observa o estado real HostOK/GuestOK e a lista de perfis do Terracotta. A lista não autentica por si só: só recebe áudio de IDs também autorizados pelo adaptador. Mudanças de sala/lista, pausa e desativação invalidam a conexão anterior. Provisionamento de socket e chaves P2P e sessão TLS Cloud continuam ausentes; o relay Cloud não está implantado.
- Adicionado autoteste no menu Astra Host Voice, sem uso de microfone: 20 quadros de silêncio RNNoise, 50 quadros Opus e recuperação de perda. O resultado é mostrado no Android que executa o teste; não foi executado neste aparelho. Validação de volume/mute em Android permanece pendente.
- Teste de referência efetivamente executado no ambiente Linux x86-64 com libopus 1.5.2: 100/100 quadros de 20 ms, mono 48 kHz, entrada senoidal, VOIP 24 kbit/s, DTX, 2920 bytes em 2 s (11,68 kbit/s), RMS de saída 2637,08 após descarte dos primeiros 10 quadros; PLC retornou 960 amostras. Não é benchmark do Poco X7 nem prova de funcionamento JNI.
- Workflow desta branch reduzido à ABI arm64, com cancelamento de builds antigos da mesma configuração, inspeção de integridade ZIP/APK, presença de libastra_rnnoise.so e libastra_opus.so em arm64-v8a e verificação de assinatura com apksigner. O APK V1.4 só deve ser anunciado como disponível após sucesso do job e publicação do artefato. Main não alterada.
