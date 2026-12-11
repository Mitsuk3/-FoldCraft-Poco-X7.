# Astra Voice V1.1 — chat de voz do host (planejado)

Este documento registra requisitos, não uma implementação.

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
