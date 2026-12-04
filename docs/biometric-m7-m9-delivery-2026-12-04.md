# Diagnóstico independente M7–M9 — 04/12/2026

## Entrega e limites

M7 e M8 foram implementados no console C++ independente, com seis novos comandos,
menus guiados, baterias e consolidados. WadaHouse/Java/SQLite não foram alterados.
M9 entrega **somente a sondagem GetDeviceIdentification**. A solicitação condiciona
os demais comandos à confirmação de compatibilidade serial; essa confirmação
física ainda não existe nesta entrega. Nenhum leitor, porta COM real ou DLL do
fornecedor foi executado nos testes. Não há aprovação física presumida.

Resultados M1–M6 informados pelo operador: 210 identificações, 81 corretas,
128 ERROR_NOT_IDENTIFIED e um ID divergente não reproduzido, em dois PCs e três
variantes, firmware 1.6.4; sete hashes preservados e quatro dedos consistentemente
não reconhecidos. M4.1: cinco correspondências entre novas capturas do médio
esquerdo. M6: cinco rejeições nova/cadastro pelos dois métodos. Esses resultados
são contexto fornecido, não foram repetidos ou verificados nesta implementação.
Não demonstram isoladamente defeito de firmware, de sensor ou falsa aceitação.

## M7 — verificação, sensor e imagem

`VERIFICAR` usa CaptureAndMatch com ID autorizado, dedo declarado e expectativa
de correspondência/rejeição. Registra retorno, score, qualidade e duração nativa.
Rejeições esperadas (-11/-18) distinguem-se de timeout/captura/comunicação;
zeros devolvidos em erro não entram nas estatísticas de medições válidas.

`TESTAR_SENSOR` consulta CheckFingerprint com estado guiado: sem dedo, com dedo,
apresentação/retirada ou dois dedos consecutivos com retirada entre eles.
Registra retorno, duração e intervalo entre sondagens. É consulta pontual após
Enter, sem polling concorrente. Antes das capturas dos novos comandos, uma consulta
confirma sensor livre; sem confirmação só uma nova ação explícita do operador
autoriza outra sondagem. Capturas aguardam retorno/timeout nativo.

`ANALISAR_IMAGEM` usa CaptureImage e oferece prévia GDI local opcional (fechar/Esc).
Pixels originais permanecem apenas na RAM, com cópia para DIB e limpeza dos buffers
próprios de imagem ao destruir. Não grava imagem nem despeja Base64. Calcula SHA-256,
dimensões, histograma de 256 níveis, média, extremos e contraste como desvio padrão.
Saturação informa frações de pixels <=5 e >=250. Contato/posição aparentes usam
diferença absoluta >20 em relação à mediana da borda, caixa e centro dos pixels
selecionados. **São métricas próprias heurísticas, não qualidade oficial nem
verificação anatômica.** Imagem vazia, dimensões >4096 por eixo ou >16 MiB são
recusadas antes de copiar. O tamanho efetivo do ponteiro é contrato do fornecedor.

## M8 — extração, merge e cadastros

`TESTAR_EXTRACAO` reutiliza uma única imagem válida em toda a bateria; origem
selecionável CaptureImage ou CaptureImageAndTemplate. Confere hash da imagem antes
e depois da extração. Registra retornos, qualidade, dimensões e hashes/comprimentos
dos templates. Compara cada produto consigo, com produtos anteriores nos dois
sentidos, com o template pareado original quando presente e com cadastro autorizado
(MatchTemplates nos dois sentidos e MatchTemplateByID). Divergência de hash não
equivale a incompatibilidade biométrica. Não há captura independente entre extrações.

`TESTAR_MERGE` captura A/B/C do mesmo dedo declarado. Exige correspondência AB,
AC e BC antes de MergeTemplates. Falha encerra toda a bateria, inclusive repetições
restantes, sem merge ou capturas posteriores. Composto M vive só na RAM. Os grupos
separam M/treino, M/cadastro, nova captura positiva independente e outro dedo negativo.
Falha/composto vazio no merge também encerra a bateria. Não chama SaveTemplate.

`COMPARAR_CADASTRADOS` trabalha com dois IDs selecionados ou matriz dos IDs cuja
consulta foi autorizada no início da sessão. Controles positivos: autocomparação e
comparação por próprio ID. Para cada par distinto: MatchTemplates(A,B), (B,A),
MatchTemplateByID(B,A) e (A,B). Correspondência inesperada é sinalizada, sem afirmar
falsa aceitação: IDs diferentes podem ter associação original desconhecida.

Scores principais excluem autocomparação, mesma imagem e treino do merge; seus
resultados aparecem separadamente, com grupos por método/contexto. Somente SUCCESS
entra em estatísticas de scores. Resultados individuais preservam código e score
brutos. Rejeição esperada é sucesso experimental, diferente de sucesso nativo.
Os tempos de tentativa incluem operador; duraçãoNativaMs mede a chamada específica.

## M9 — limite deliberado de compatibilidade

`DiagnosticoSerialIDBio.ps1` e `IDBioSerialProtocol.psm1` não usam Java/JNA/DLL.
Abertura exclusiva via SerialPort, uma transmissão `GetDeviceIdentification`+LF,
115200/8N1, sem handshake e DTR/RTS desligados. Preview retorna antes de criar a porta.
Timeout configurável 100–30000 ms (padrão 5000), frame limitado a 512 bytes,
ASCII imprimível, LF/CRLF, código int32, delimitadores e campos de identidade
validados. Não registra frame bruto. Porta ocupada, erro, timeout, resposta parcial,
excesso de dados ou formato inesperado encerram sem comando alternativo ou baud rate
alternativo. O transporte TTL pela COM USB continua hipótese.

Após resposta sintaticamente válida, esta versão também encerra; preserve o log
para confirmar compatibilidade no experimento assistido. Os comandos ReadBio,
GetTemplate, GetImage, GetImageImmediate, GetFingerprint, CaptureTemplate, IdentifyBio,
MatchFingerprint, ExtractTemplate, MergeTemplates, MatchTemplates e MatchTemplateByID
**ainda não estão implementados no transporte serial**. Não há envio genérico.
Operações com payload Base64/CRC ficam para depois da condição exigida pelo pedido.
GetDeviceIdentification não leva CRC. O manual descreve o polinômio, mas isso não
resolve sozinho inicialização, reflexão, XOR final e escopo exato de bytes para
adotar uma implementação definitiva nos comandos seguintes.

Referências consultadas: [API C++ oficial](https://www.controlid.com.br/docs/idbio-pt/3_cpp_reference/)
e [manual serial oficial, revisão 1.3](https://www.controlid.com.br/manual/idbio-rs232.pdf).
Manual inspecionado por extração textual; tentativas de renderização remota falharam.
Nenhuma atualização de firmware foi baixada. IDBIO.zip, V1.7.1.zip e cópia local de
idbio-rs232.pdf não foram encontrados na busca deste workspace; não se afirma
verificação de hashes desses arquivos ausentes.

## ABI e preservação do fornecedor

Assinaturas vêm dos headers C oficiais, via decltype; inteiros int32/int64/uint32
e buffers byte*, sem assinaturas inferidas do Java. As cinco funções adicionais
foram confirmadas por leitura estática dos exports PE AMD64 nas três variantes,
sem LoadLibrary. x64 usa a ABI Windows correspondente; não foi criado cliente x86.

| Função | Entradas/saídas principais | Liberação |
|---|---|---|
| CaptureAndMatch | int64 ID; int32* score/qualidade | sem buffer |
| CheckFingerprint / CaptureImage | byte** imagem; uint32* largura/altura | FreeByteArray |
| ExtractTemplateFromImage | uint32 largura/altura; const byte* imagem; char** template; int32* qualidade | FreeString |
| MergeTemplates | três const char*; char** composto | FreeString |

Saídas são copiadas e liberadas por RAII, inclusive retornos de erro com ponteiro.
Falha na liberação interrompe a sessão, sem recuperação automática. Terminate é
tentado após retorno das operações de sessão inicializada. Não há execução paralela.

Os 63 arquivos distribuídos no ZIP são byte a byte iguais no SDK antigo e no novo
diretório recebido. Arquivos adicionais locais foram preservados. SHA-256:

| Item | SHA-256 |
|---|---|
| IDBIO_SDK.zip | 79be2fb2cb37f3212e7b0501bff60a1b9d736f02973dafc25599e843dd878deb |
| EXTERNAL_WIN64 | e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702 |
| EXTERNAL_WIN32_X64 | c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60 |
| EMBEDDED_X64 | 76b4e5d43b69e5da3b7cfffc9ff3c575fc288f761fd00fe3abc89f1cd0333a5f |
| idbio-diagnostic.exe desta entrega | 64d4aba751352fd90a4055b4b10f768239d7352c65d0f52a669ef91d6ec940c8 |
| JAR WadaHouse preservado | b3ced98a37ef9187002de69ea34fc3d03d10bfcf0605234855bd778952a5024c |

O SDK original não foi modificado. Não houve acesso ao SQLite, chave, parâmetros,
buzzer, templates físicos, firmware ou drivers. Preservação física dos sete
templates não foi medida novamente: não houve contato com o equipamento.

## Uso e distribuição

Pacote: `target/idbio-portable-2026-12-04-m7-m9.zip`; instruções completas no LEIA-ME
incluído, também em `biometric-test/native/PORTABLE.txt`. Contém executável x64
próprio, scripts e SHA256SUMS; exclui SDK, DLL/JAR, mock, driver e firmware.
SHA-256 do ZIP: `2292cd144c32a921a748e76bf1fc6d711cf62c0b617d7a0504901da2fb2a86f8`.
Runtime MSVC estático /MT; sem Java/JNA. Execução em outro PC permanece pendente.
Não presuma direito de redistribuição do SDK: forneça-o separadamente por meio autorizado.

Launcher resolve o executável junto ao próprio script primeiro, aceita -Executable
e mantém fallback de desenvolvimento. Scripts têm BOM UTF-8 para Windows PowerShell
5.1; console e logs são UTF-8. -LogPath opcional cria arquivo novo com BOM, recusa
sobrescrever e interrompe com falha de gravação. Sem opção não grava log próprio.
Logs contêm IDs/hashes/dedos declarados; guarde em acesso restrito. Conteúdo de
templates e pixels não é impresso nem persistido pelo diagnóstico.

## Validações executadas

- Build C++ x64: MSVC 19.29 (VS2019 BuildTools), Windows SDK 10.0.19041,
  `biometric-test/native/build.cmd` com vcvars64.bat. Executável compilado com /utf-8.
- `biometric-test/native/test.ps1`: 27 cenários anteriores aprovados.
- `biometric-test/native/test-advanced.ps1`: 26 cenários M7/M8 aprovados, incluindo
  rejeição, timeout, comunicação, sensor ocupado, tamanho inválido, reextração,
  mutação de imagem, pré-condição/erro/vazio no merge, matriz, cancelamento.
  Mock confirma alocações=liberações, outstanding=0 e overlap=0; conteúdo não vazou.
- `idbio-analysis-test.exe`: pixels sintéticos, histograma, saturação, contato,
  DIB/stride, buffers inválidos e limites de janela em 1366×768, 1680×900 e 1920×1080.
  Não houve inspeção visual da janela, rolagem/teclado reais ou imagem física.
- `biometric-test/native/test-serial.ps1`: 17 casos sintéticos aprovados no PS7.6.9
  e 17 no Windows PS5.1.26100.4768, incluindo timeout, frame incompleto/excedente,
  código de erro e abertura ocupada; somente transporte falso.
- `biometric-test/native/test-portable.ps1`: oito cenários aprovados nas duas versões:
  executável local, override, fallback, UTF-8/BOM e serial Preview com proteção de log.
  Usa executável fixture sem SDK; cópias de DLL são apenas arquivos, nunca carregadas.
- PE/exports, hashes e igualdade dos arquivos distribuídos conferidos estaticamente.

Não executada suíte Maven: nenhum componente Java/FXML/CSS foi modificado; o JAR
existente permaneceu intacto. Nenhuma bateria física foi disparada ao final.
Pendentes: homologação assistida M7/M8, prévia real e portabilidade em outro PC;
compatibilidade serial M9 antes de implementar as operações posteriores e CRC.
Relatórios anteriores e pacotes anteriores foram preservados.
