# Fase 4.1 — Gestão de turmas e horários

Documento consolidado da entrega de 16/11/2026. Substitui as descrições parciais
anteriores e reúne a implementação inicial, os ajustes de horários, o autocomplete,
a conversão das telas para FXML e as máscaras declarativas.

## Situação e divisão da fase 4

| Etapa | Escopo | Situação |
| --- | --- | --- |
| 4.1 | Turmas, professores, horários recorrentes, matrículas e programação semanal | Implementada; validação técnica registrada abaixo |
| 4.2 | Gestão de aulas e frequência | Próxima etapa; não implementada nesta entrega |
| 4.3 | Identificação contínua e frequência biométrica | Etapa posterior à 4.2 |

Os horários desta entrega são recorrências semanais, não aulas realizadas. Nenhuma
presença, autorização de entrada ou acionamento de fechadura é criado pela gestão
acadêmica ou pela identificação biométrica atual.

## Funcionalidades entregues

### Turmas e programação semanal

O menu **Turmas e Horários** permite pesquisar por nome, modalidade, professor e
situação. A tabela mostra nome, modalidade, nível, responsável, alunos matriculados,
capacidade, vagas e situação. Selecionar uma turma carrega seus dados e associações.
A seleção é preservada após atualizações quando ainda atende aos filtros.

A aba **Dados da turma** inclui criação, edição e ativação/desativação. O nome é
obrigatório e único, inclusive entre inativas, após normalizar acentos, caixa e
espaços excedentes. Modalidade e nível são texto livre. Capacidade vazia significa
sem limite; quando definida, deve ser positiva e comportar as matrículas ativas.

Desativar preserva docentes, horários e matrículas, impede novas matrículas e retira
a turma da programação semanal ativa. A aba **Programação semanal** apresenta os
horários por dia e hora, limitados às turmas que o operador pode consultar.

### Professores e histórico

Professores são contas ativas de `app_user` com perfil TEACHER, cadastradas em
**Usuários**; não há outro cadastro docente ou autenticação separada. Uma turma pode
existir sem professores, ter no máximo um responsável vigente e vários auxiliares.
A aba **Professores e histórico** permite associar, definir responsável e encerrar
a atuação. Trocar responsável preserva o histórico e mantém o anterior como auxiliar
vigente. Encerrar atuação não apaga registros.

### Horários: inclusão, edição e ações em lote

Uma turma pode ter vários horários: segunda à tarde, terça à noite, quarta à noite,
ou mais de um intervalo no mesmo dia. Dia da semana, início e fim ficam alinhados
horizontalmente. Os horários são locais, em minutos, no mesmo dia, com início
anterior ao fim. Intervalos consecutivos são permitidos.

| Controle | Comportamento |
| --- | --- |
| Adicionar horário | Cria outro horário com os valores do formulário |
| Selecionar uma linha | Carrega o horário para edição |
| Salvar alterações | Salva o horário selecionado; fica desativado sem seleção |
| Limpar formulário | Encerra a edição e prepara uma nova inclusão |
| Checkbox por linha | Marca os horários para aplicar uma ação |
| ComboBox e Aplicar ação | Editar, Excluir, Ativar ou Desativar, conforme a seleção e a situação |

**Editar** exige exatamente uma marcação. **Excluir**, **Ativar** e **Desativar**
aceitam várias, com confirmação identificando os intervalos. Sem marcações ou sem
escolher a ação, a tela orienta o usuário e não altera dados.

A edição cria uma nova versão e preserva a anterior. A tabela operacional mostra
somente as versões atuais não excluídas, inclusive as inativas. Editar uma versão
inativa não a ativa automaticamente. Excluir é uma exclusão lógica: retira o horário
da programação e conserva o registro para histórico e relacionamentos futuros.
Ativações revalidam sobreposições. Alterações em lote são transacionais: uma linha
obsoleta, excluída ou um conflito impeditivo reverte o lote inteiro.

### Conflitos de horário

| Situação | Regra vigente |
| --- | --- |
| Sobreposição de horários ativos da mesma turma | Bloqueada; confirmação não permite ultrapassar a regra |
| Horários consecutivos, como 19:00–20:00 e 20:00–21:00 | Permitidos |
| Sobreposição entre turmas ativas diferentes | Apresentar turma, dia e intervalo e perguntar se deseja prosseguir |
| Professor compartilhado nas turmas em conflito | Destacar essa condição na mesma confirmação |
| Cancelar o aviso | Informar cancelamento e manter os dados anteriores |

A confirmação aprova somente os IDs das versões apresentadas. O serviço revalida
os conflitos dentro da transação; um novo conflito exige outra confirmação.
Ativar uma turma e associar um professor também usam o tratamento confirmável entre
turmas. Editar dados de uma turma já ativa não exige confirmar novamente sua
programação inalterada.

### Alunos, matrículas e transferências

A aba **Alunos e matrículas** permite matricular aluno ativo, encerrar matrícula e
transferir para outra turma. As tabelas preservam as matrículas encerradas. Uma
rematrícula cria outro registro. Encerrar libera a vaga; duplicidade de matrícula
ativa e capacidade excedida são recusadas.

Transferir encerra a origem e abre o destino na mesma transação, após confirmação
identificando aluno e turma de destino. O destino deve estar ativo, ter vaga e não
possuir matrícula ativa do aluno. Qualquer falha, inclusive SQL, reverte ambas as
alterações. Não há transferência parcialmente concluída.

### Autocomplete de alunos

O ComboBox usa `AutoCompleteComboBox<Student>` adaptado da classe fornecida. Filtra
pelo início do nome, ignorando acentos e caixa, sobre a lista de alunos ativos já
carregada; não consulta o banco a cada tecla. Apagar a pesquisa restaura a lista
completa. Nome e ID permitem distinguir homônimos.

A origem independente evita perder opções após filtros sucessivos. O componente
suporta colagem, apagamento, navegação e seleção por teclado. Enter confirma a
opção destacada ou uma sugestão única; nomes ambíguos e texto livre sem escolha
não são convertidos em aluno. A matrícula usa a seleção real e informa quando
falta escolher uma sugestão. Recarregar a origem preserva somente escolhas válidas.

### Política de feedback

Falhas de validação e de operação são apresentadas em português, com orientação
quando possível, além da mensagem contextual. `UserFeedback` centraliza alertas;
`AsyncAction` fornece o tratamento padrão e permite especializar os conflitos.
A biometria mantém seu tratamento especializado. Seleção ausente, resultados e
cancelamentos também são informados. A política está registrada no AGENTS.md.

## Interface em FXML e componentes

Todas as telas têm layouts em `src/main/resources/fxml`, preservando o tema CSS,
os agrupamentos, espaçamentos, ícones e IDs existentes. Formulários, menus, abas e
colunas são editáveis no Scene Builder. Controllers coordenam eventos, permissões,
conversores, bindings e chamadas aos serviços. Classes `*View` são carregadores.

| Arquivo FXML | Responsabilidade / controller |
| --- | --- |
| `login.fxml` | Login / `LoginController` |
| `main-window.fxml` | Janela e menu / `MainController` |
| `account.fxml` | Perfil e senha / `AccountController` |
| `users.fxml` | Contas e permissões / `UserManagementController` |
| `students.fxml` | Cadastro e pesquisa de alunos / `StudentController` |
| `student-biometrics.fxml` | Biometria e inventário / `StudentBiometricController` |
| `training-classes.fxml` | Todas as abas acadêmicas / `TrainingClassController` |
| `components/placeholder-card.fxml` | Cartão compartilhado de Dashboard e Planos / `PlaceholderController` |
| `components/diagnostic-details.fxml` | Detalhes expansíveis de alertas biométricos |

A biometria é uma seção reutilizável incluída com `fx:include`. O FXMLLoader usa a
fábrica de controllers do Spring para a tela de alunos e seu include, mantendo a
comunicação entre seleção do aluno e captura. Cada abertura recebe sua própria
árvore visual e controller. Perfis sem permissão não exibem nem consultam a seção
biométrica. Diálogos padrão `Alert` e células dinâmicas continuam na API JavaFX.

O guia [fxml-views.md](fxml-views.md) detalha edição no Scene Builder, dependências
de ícones, componentes e preservação de `fx:id`, IDs e handlers. A orientação para
construir novas telas em FXML está incorporada ao AGENTS.md.

## Máscaras declarativas

A API da classe `MaskedTextField` fornecida foi adaptada ao pacote
`br.com.wadahouse.view`, sem dependências do Armaria ou Lombok. Início e fim agora
usam a máscara no próprio FXML:

```xml
<?import br.com.wadahouse.view.MaskedTextField?>
<MaskedTextField fx:id="start" id="class-start" mask="##:##"
                 promptText="HH:mm" prefWidth="110" maxWidth="110" />
```

O antigo `TimeTextField` e a instalação de máscara no controller foram removidos.
O componente usa TextFormatter para manter digitação incremental, cursor, colagem,
seleção, substituição, exclusão e desfazer/refazer. Aceita `setText` com conteúdo
bruto ou formatado; `plainText` oferece o conteúdo sem literais. Campos vazios
continuam vazios, mostrando o prompt; posições incompletas aparecem como `_` após
iniciar o preenchimento. Edições inválidas ou longas demais são recusadas por inteiro.

Além de `#` para dígitos, a API suporta `?` (letra), `U`/`L` (maiúscula/minúscula),
`A` (alfanumérico), `H` (hexadecimal), `*` (livre, exceto o placeholder) e escape
com apóstrofo. A máscara `###.###-#` pode ser declarada como no exemplo fornecido.
Obrigatoriedade, completude e faixa válida permanecem nas validações: `99:99`
passa no formato numérico, mas o cadastro informa que não é uma hora válida.

O Maven gera um JAR exclusivo do componente, sem Spring, para a biblioteca do
Scene Builder: `target/wadahouse-0.1.0-SNAPSHOT-scene-builder-components.jar`.
O executável principal mantém seu nome. Datas continuam em DatePicker e campos
livres/variáveis, como telefone e busca, não receberam máscaras fixas novas.

## Permissões

| Perfil | Acesso ao módulo acadêmico |
| --- | --- |
| ADMIN / DEVELOPER | Administração de turmas, professores, horários e matrículas |
| TEACHER | Consulta e gestão de horários apenas de turmas com atuação vigente |
| STUDENT | Sem acesso à administração acadêmica nesta etapa |

As permissões são `VIEW_CLASSES`, `MANAGE_CLASSES`, `MANAGE_CLASS_SCHEDULES` e
`MANAGE_CLASS_ENROLLMENTS`. TEACHER recebe consulta e gestão de horários, mas não
pode editar turmas, professores ou matrículas, nem obter listas gerais para
matrícula. A restrição também é aplicada em chamadas diretas ao serviço. Nenhum
perfil persistido é reescrito pela entrega.

## Persistência, histórico e concorrência

| Tabela | Finalidade |
| --- | --- |
| `training_class` | Dados, nome normalizado único, capacidade e situação da turma |
| `class_teacher` | Turma/professor, função e período de atuação |
| `class_schedule` | Dia ISO 1–7, início/fim, situação, versão anterior e exclusão lógica |
| `class_schedule_event` | Ação de horário, operador e instante |
| `class_enrollment` | Turma/aluno, matrícula, encerramento e observações |
| `academic_write_lock` | Linha técnica para adquirir o bloqueio de escrita SQLite |

FKs usam ON DELETE RESTRICT; índices únicos impedem duplicidades vigentes de
professor, responsável e matrícula. Migrações idempotentes preservam bancos
existentes, incluindo a adição de `class_schedule.deleted_at`. Instantes de
auditoria são UTC; recorrências são locais da academia.

`TrainingClassService` concentra as regras e usa `TrainingClassRepository` para
SQL. Escritas usam TransactionTemplate, adquirem o bloqueio SQLite antes de ler
capacidade/conflitos e revalidam o operador antes do commit. Isso protege a última
vaga também entre contextos/instâncias no mesmo banco. I/O ocorre fora da thread
gráfica; resultados de páginas encerradas ou sessões alteradas são descartados.

## Biometria real e remoção da simulação

A gestão real permanece em **Alunos**: escolha de dedo, captura, associação local,
consulta ao leitor, identificação e inventário das digitais presentes. Uma digital
sem vínculo pode ser associada a aluno existente, com confirmação de titularidade.
A exclusão do aparelho exige confirmação identificando ID, leitor e titular conhecido;
a desvinculação remove somente a associação local. Operações concluídas e erros
usam os modais especializados; falhas parciais mantêm referências para conferência.

Não há cadastro de biometria simulada nem coluna correspondente nos alunos.
Foram removidos da produção `AccessAttempt`, `BiometricRepository`,
`AccessAuthorizationService`, `BiometricSimulationService`, `BiometricDevice`,
`SimulatedBiometricDevice`, `BiometricAccessView` e os menus operacionais antigos
Controle de Acesso/Histórico e suas permissões exclusivas. Não havia dependência
Maven exclusiva a retirar.

Tabelas legadas `simulated_biometric` e `access_attempt` são preservadas quando já
existem, mas não são criadas em bancos novos nem usadas operacionalmente. Seus
dados não viram frequência real. O contrato `BiometricReader`, adaptador Control iD,
SDK, JNA e a gestão biométrica real foram preservados. Mocks de leitor permanecem
somente para testes. Detalhes da integração estão em [phase3-biometrics.md](phase3-biometrics.md).

## Arquivos principais da entrega

Os caminhos Java abaixo são relativos a `src/main/java/br/com/wadahouse`.

- Domínio: `model/TrainingClass.java`, `ClassTeacher.java`, `ClassSchedule.java`,
  `ClassEnrollment.java` e permissões em `Permission.java`.
- Persistência e regras: `repository/TrainingClassRepository.java`,
  `service/TrainingClassService.java` e `AuthorizationService.java`.
- Controllers: `MainController`, `StudentController`, `LoginController`,
  `AccountController`, `UserManagementController`, `TrainingClassController`,
  `StudentBiometricController` e `PlaceholderController`.
- Carregadores e componentes: `view/FxmlViews.java`, `ViewBindings.java`,
  `MaskedTextField.java`, `AutoCompleteComboBox.java`, `AsyncAction.java`,
  `UserFeedback.java` e as classes `*View` correspondentes.
- Layouts: os nove FXML listados acima e o tema CSS existente.
- Build e documentação: `pom.xml`, `AGENTS.md`, `README.md`, este documento,
  `docs/fxml-views.md` e o guia de biometria da fase 3.

Testes novos/ampliados incluem `TrainingClassServiceTest`, `TrainingClassUiTest`,
`LegacySimulationRemovalTest`, `AuthorizationTest`, `NavigationUiTest`,
`AutoCompleteComboBoxUiTest`, `MaskedTextFieldUiTest`, `StudentBiometricServiceTest`
e `StudentBiometricUiTest`.

## Validação técnica da entrega

Validação concluída em 16/11/2026. Os testes JavaFX foram executados em processos
separados porque a plataforma não reinicia no mesmo processo.

| Verificação | Resultado final |
| --- | --- |
| `verify` | BUILD SUCCESS; 115 testes encontrados, 110 aprovados e 5 gráficos opt-in ignorados nesta invocação |
| `MaskedTextFieldUiTest` | Aprovado separadamente: carga FXML, digitação incremental, cursor, colagem, edição, exclusão, undo/redo, propriedades e tokens numéricos/alfanuméricos |
| `TrainingClassUiTest` | Aprovado separadamente: turmas, professores, máscara FXML, validações, conflitos, edição, lote, matrículas, transferências e programação |
| `NavigationUiTest` | Aprovado separadamente: login/senha, navegação, alunos, permissões e ausência de consulta biométrica para perfil sem permissão |
| `StudentBiometricUiTest` | Aprovado separadamente, com leitor mock, incluindo captura, vínculo, inventário, exclusão, cancelamento e alertas |
| `AutoCompleteComboBoxUiTest` | Aprovado separadamente: pesquisa, homônimos, seleção, teclado e atualização da origem |
| Conferência visual | Tela atual de horários e seção biométrica inspecionadas nas capturas dos testes |
| Inspeção dos JARs | Nove FXML idênticos aos fontes; componente isolado com três classes idênticas às do executável; sem TimeTextField ou os antigos painéis Java |

Foram aprovados os 110 testes gerais e os cinco gráficos, sem falhas. O executável
atualizado é `target/wadahouse-0.1.0-SNAPSHOT.jar`. O artefato
`target/wadahouse-0.1.0-SNAPSHOT-scene-builder-components.jar` serve exclusivamente
para importar `MaskedTextField` no editor; não é outra versão da aplicação.

Comandos PowerShell na raiz do projeto; os argumentos `-D` estão entre aspas para
preservar sua interpretação. O cache temporário foi reutilizado neste ambiente:

```powershell
$testRepo = Join-Path $env:TEMP 'wadahouse-maven-repository'
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" verify
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=TrainingClassUiTest" "-Dwadahouse.classesUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=NavigationUiTest" "-Dwadahouse.uiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=StudentBiometricUiTest" "-Dwadahouse.biometricUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=AutoCompleteComboBoxUiTest" "-Dwadahouse.autocompleteUiTest=true" test
.\mvnw.cmd -B "-Dmaven.repo.local=$testRepo" "-Dtest=MaskedTextFieldUiTest" "-Dwadahouse.masksUiTest=true" test
```

O parâmetro de cache é opcional na máquina do operador. Os testes automatizados
usam SQLite temporário e leitor desabilitado/mock. Não alteram o banco operacional
nem capturam, cadastram ou removem digitais físicas. A inspeção de layout usa as
capturas dos testes gráficos; não substitui a aceitação manual com dados autorizados.

## Roteiro de aceitação manual

1. Entre como ADMIN/DEVELOPER sem leitor conectado. Confira navegação, contas,
   alunos, turmas e ausência dos menus simulados.
2. Crie contas TEACHER e alunos de teste autorizados. Crie uma turma com capacidade
   e outra sem limite; confira nome duplicado, capacidade inválida e alertas.
3. Associe responsável e auxiliar; troque o responsável e encerre uma atuação.
   Confira histórico e inexistência de dois responsáveis vigentes.
4. Adicione segunda à tarde, terça e quarta à noite. Teste digitação, colagem,
   correção, exclusão e desfazer/refazer. Tente hora incompleta, inválida e invertida.
5. Tente sobreposição na própria turma: deve falhar. Em outra turma, teste
   Cancelar/Prosseguir; confira o destaque quando o professor é compartilhado.
6. Selecione linha e salve alterações; limpe o formulário e confira o botão
   desativado. Marque uma/várias linhas e teste Editar, Ativar, Desativar e Excluir.
   Aplique sem marcação ou sem escolher a ação e confira a orientação.
7. Pesquise alunos pelo início do nome, com acentos e caixa diferentes. Teste
   homônimos, colagem, apagar pesquisa e texto livre sem escolher sugestão.
8. Matricule até a capacidade; tente duplicidade e excesso. Encerre, rematricule
   e transfira para turma com e sem vaga. Confira rollback e histórico.
9. Desative turma e confira a programação. Reabra a aplicação para confirmar
   persistência. A ativação deve revalidar os conflitos.
10. Como TEACHER, consulte e ajuste somente suas turmas vigentes; confira a ausência
    de administração de professores/matrículas e de consultas biométricas. Como
    STUDENT, confira a indisponibilidade do módulo acadêmico.
11. Importe o JAR do componente e os JARs Ikonli no Scene Builder, abra os FXML e
    confira máscaras, colunas e estilos. Preserve IDs e handlers ao personalizar.
12. Para aceitação do hardware, use somente cadastros/digitais de teste autorizados
    e o roteiro da fase 3. Não é necessário apagar digitais para validar a fase 4.1.

## Limitações e próximos passos

Não há controle de salas, lotação simultânea ou conflitos de alunos entre turmas.
Horários que cruzam meia-noite devem ser separados em dois intervalos. A programação
é uma tabela semanal, sem calendário de eventos datados. Professores são contas
TEACHER, sem cadastro docente independente.

Exclusão física de turmas, feriados, reposições, aulas extraordinárias, geração de
aulas, lançamentos de presença, regras financeiras, pontuação e acionamento físico
ficam fora desta entrega. O hardware e o Scene Builder não são exercitados pelos
testes automatizados. A próxima etapa é a **fase 4.2 — Gestão de aulas e frequência**;
a identificação contínua e a frequência biométrica ficam para a fase 4.3.
