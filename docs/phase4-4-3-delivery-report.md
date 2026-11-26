# Fase 4.4.3 — entrega de sinalização sonora

Data: 25/11/2026.

## Implementação

- `model.SoundEvent` representa resultados efetivos; `OperationFeedback` protege
  a operação contra falhas de seus consumidores. O monitor emite o evento no mesmo
  ponto em que publica o resultado usado pelo terminal. Assinar/reabrir o terminal
  não reproduz resultados anteriores. O áudio independe de login/página visível.
- `view.SoundService` mantém o mapeamento dos 11 arquivos e cache por efeito,
  com `AudioClip` para WAV e MP3. JavaFX permanece fora dos serviços de negócio.
  Carregamento/reprodução usam um executor exclusivo e uma fila limitada a um
  próximo evento. Um novo efeito substitui o anterior, sem acumular sobreposições.
  Recurso ausente/inválido gera aviso e fica desabilitado no cache até reiniciar;
  falha de carregamento ou reprodução não retorna ao monitor/agendador.
- Sucesso de presença e de cadastro é emitido após confirmação das transações.
  Duplicidade, pendência, digital desconhecida e sem vínculo têm efeitos distintos.
  Sem matrícula/aula elegível ou aula inválida usa o aviso de nenhuma aula elegível;
  aluno inativo/ausência existente/erro de operação usa erro no registro.
  Cancelamento voluntário do cadastro não emite erro.
- Desconexão exige transição de leitor previamente operacional. Novas tentativas
  falhas são silenciosas. Reconexão exige comunicação positiva depois dessa
  indisponibilidade; conexão inicial não produz efeito de reconexão.
- Timeouts, captura sem dedo, espera, renovação, consultas ao dispositivo,
  abertura/fechamento do terminal, Dashboard e automação de aulas são silenciosos.
- `javafx-media` usa a mesma versão 21.0.13 dos demais módulos. Os recursos são
  localizados pelo classpath. Para o JAR Spring Boot, o endereço `jar:nested` é
  adaptado a `jar:file` do mesmo recurso em `BOOT-INF/classes`, pois JavaFX 21 não
  aceita o protocolo `nested`. Nenhum áudio é extraído, convertido ou localizado
  por caminho absoluto configurado no sistema.

## Buzzer físico

O SDK Java 1.7.0 instalado foi inspecionado com `javap`: oferece
`GetParameter(ConfigParam)` e `SetParameter(ConfigParam,String)`;
`ConfigParam.BUZZER_ON` corresponde ao parâmetro 4 da
[referência oficial Control iD](https://www.controlid.com.br/docs/idbio-pt/2_c_reference/).

A propriedade `wadahouse.biometric.buzzer-enabled` tem padrão `false`, também
configurável por `WADAHOUSE_BIOMETRIC_BUZZER_ENABLED`. O adaptador consulta e
preserva o original em memória/log, escreve apenas quando necessário e confirma
por nova leitura e consulta ao dispositivo, após inicializar e antes de capturar.
Não há escrita por ciclo. Configuração recusada não impede inicialização.
Divergência de confirmação ou falha inesperada de identificação provoca tentativa
de restaurar o original, também com leitura de confirmação. Timeout, ausência de
dedo e cancelamento não provocam restauração. Falha na restauração fica no log.
O ciclo estabilizado da fase 4.4.2 e os parâmetros de reconhecimento permanecem.

Na validação física em COM5, iDBio Pro, firmware 1.6.4:

- Leitura original: **BUZZER_ON=1**; escrita e confirmação: **BUZZER_ON=0**.
- Três capturas ociosas consecutivas: **30.392 ms, 30.373 ms e 30.360 ms**.
  Cada timeout foi seguido de consulta positiva ao dispositivo, sem cancelamento.
- O operador confirmou **ausência de bipes nos três ciclos**.
- A leitura assistida retornou uma identificação conhecida e a consulta posterior
  ao leitor foi bem-sucedida. O operador ouviu o efeito MP3 de digital sem vínculo.
  O processo isolado não consultava associações acadêmicas; esse aviso era o
  resultado deliberado do teste, não um diagnóstico do vínculo no banco real.
- O operador confirmou a reprodução da confirmação WAV em **50%**, a redução em
  **20%** e o silêncio com os sons **desativados**.
- Processo encerrado normalmente. Nenhum banco foi aberto pelo teste físico;
  nenhuma frequência ou template foi criado, alterado ou excluído. O template
  900001 foi preservado. Como a identificação permaneceu funcional, o buzzer ficou
  desativado; não houve motivo para restaurar o original 1.

## Configurações da Academia

Nova seção FXML **Sinalização sonora**: habilitação, volume 0–100% e **Testar som**.
Padrão: habilitado, 50%. Preferências ficam em registro institucional único
`sound_settings`, criado idempotentemente, sem recriar bancos existentes.
São salvas junto aos dados/logotipo/tolerância, na mesma transação e revisão,
por `AcademySettingsService` com `MANAGE_ACADEMY_SETTINGS`. Falha/conflito mantém
rascunho. Cancelar, navegação, logout e fechamento usam a proteção já existente.
A prévia de teste não persiste configurações nem executa biometria/frequência.
Após o commit, o adaptador recebe as preferências atualizadas em memória.

## Recursos e duração

Todos os arquivos pedidos estão disponíveis. `ffprobe` verificou as durações;
SHA-256 confirmou que os 11 arquivos copiados são idênticos aos da origem.
Não houve conversões nem alterações/exclusões na pasta de origem.

| Evento | Arquivo | Duração |
| --- | --- | ---: |
| Presença registrada | attendance-success.wav | 2,544 s |
| Presença duplicada | attendance-duplicate.wav | 1,000 s |
| Erro no registro | attendance-error.mp3 | 0,528 s |
| Atribuição pendente | attendance-pending.mp3 | 2,247 s |
| Digital desconhecida | fingerprint-unknown.mp3 | 1,080 s |
| Digital sem vínculo | fingerprint-unlinked.mp3 | 1,228 s |
| Nenhuma aula elegível | no-eligible-class.mp3 | 1,216 s |
| Leitor desconectado | reader-disconnected.mp3 | 1,080 s |
| Leitor reconectado | reader-reconnected.wav | 1,000 s |
| Cadastro concluído | enrollment-success.mp3 | 2,448 s |
| Falha no cadastro | enrollment-error.mp3 | 1,080 s |

Nenhum efeito é excessivamente longo; os de presença registrada, cadastro
concluído e atribuição pendente ultrapassam 2 s e são os mais demorados para uso
repetido. Foi mantida a seleção fornecida. A versão WAV de fingerprint-unknown
não foi usada; somente o MP3 solicitado está empacotado.

Origem informada pelo responsável: Pixabay (mensagem “pixabau”). Autores, links
específicos e documentos de licença ainda não foram fornecidos. Não foi presumida
licença de redistribuição. Registro em
[`LICENSES.md`](../src/main/resources/sounds/LICENSES.md).

## Testes e empacotamento

Bateria direcionada, com SQLite temporário e leitor/SDK mockados:

```powershell
.\mvnw.cmd -B test '-Dtest=SoundServiceTest,AcademySettingsServiceTest,BiometricAttendanceMonitorTest,StudentBiometricServiceTest,ControlIdBiometricReaderTest,BiometricConfigurationTest,AttendanceAutomationTest,TrainingAttendanceServiceTest'
.\mvnw.cmd -B test '-Dtest=AcademySettingsUiTest' '-Dwadahouse.settingsUiTest=true'
```

Após encontrar a incompatibilidade do protocolo `nested` no teste do JAR, foi
adicionado o ajuste de URL e executada somente a regressão de áudio afetada:

```powershell
.\mvnw.cmd -B test '-Dtest=SoundServiceTest'
.\mvnw.cmd -B -DskipTests package
```

| Classe | Casos no resultado final | Resultado |
| --- | ---: | --- |
| SoundServiceTest | 4 | Aprovado |
| AcademySettingsServiceTest | 8 | Aprovado |
| BiometricAttendanceMonitorTest | 34 | Aprovado |
| StudentBiometricServiceTest | 33 | Aprovado |
| ControlIdBiometricReaderTest | 29 | Aprovado |
| BiometricConfigurationTest | 3 | Aprovado |
| AttendanceAutomationTest | 31 | Aprovado |
| TrainingAttendanceServiceTest | 25 | Aprovado |
| AcademySettingsUiTest (invocação separada) | 1 | Aprovado |

Total: **168 casos distintos aprovados**, sem falhas/erros/ignorados. O teste de
áudio foi repetido apenas porque seu componente mudou para corrigir o JAR.
A suíte completa não foi executada e o empacotamento não disparou testes.

A verificação gráfica cobriu 1366×768, 1680×900 e 1920×1080, rolagem até o rodapé,
limites horizontais dos novos controles, teclado no slider, persistência e
descarte das preferências. As capturas existentes do teste foram inspecionadas,
sem cortes na nova seção. Evidências em `target/academy-settings/`.

Uma sonda JavaFX separada, iniciada pelo `PropertiesLauncher` do executável,
carregou os **11 AudioClips a partir dos recursos do JAR** e os reproduziu em
sequência com volume zero, sem erro. A sonda inicial de reprodução rápida sem
inicializar o toolkit JavaFX encerrou prematuramente; o ensaio final inicializou
o toolkit como a aplicação e concluiu os 11 efeitos. A verificação de carga sem
reprodução também aprovou todos os arquivos. Logs locais:
`target/phase4-4-3-tests.log`, `target/phase4-4-3-settings-ui.log`,
`target/phase4-4-3-audio-regression.log`, `target/phase4-4-3-packaged-audio.log`,
`target/phase4-4-3-packaged-playback.log` e `target/phase4-4-3-package.log`.

Executável: **`target/wadahouse-0.1.0-SNAPSHOT.jar`**.

## Limitações

- Validação física restrita ao leitor/firmware descrito e às confirmações do operador.
- Presença persistida, duplicidade, pendência, cadastro/falha/cancelamento e
  transições de desconexão/reconexão foram cobertos com mocks e bancos temporários;
  não houve homologação física de todos esses fluxos acadêmicos.
- Os 11 formatos foram verificados no JavaFX do JAR; a confirmação auditiva do
  operador cobriu o MP3 sem vínculo, o WAV de confirmação, volume e desativação.
- Autoria e licenças específicas dos áudios permanecem pendentes.
- A revisão protege concorrência entre telas; não há notificação em tempo real
  de preferências modificadas por outra instância da aplicação.
