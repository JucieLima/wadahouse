# Entrega — WadaHouse fase 4.4.1

Ajuste de acesso ao monitor biométrico pelo menu lateral. Data: 25/11/2026.

## 1. Resumo

O terminal do aluno da fase 4.4 passou a ter acesso direto no menu lateral principal, com o item **Monitor biométrico** (ícone de impressão digital) posicionado logo após **Aulas e Frequência**. O item abre a janela existente do terminal, sem tela intermediária de configuração ou administração do leitor.

Nenhum componente de apresentação foi recriado: a janela, o controller e a política de posicionamento da fase 4.4 foram reutilizados. O acesso pelo Dashboard permanece inalterado.

## 2. Arquivos modificados

- `src/main/resources/fxml/main-window.fxml`: novo `Button` `nav-terminal` (`fx:id="terminalButton"`), texto "Monitor biométrico", ícone `mdi2f-fingerprint`, handler `#terminalAction`, posicionado após `nav-sessions`.
- `src/main/java/br/com/wadahouse/controller/MainController.java`: campo FXML `terminalButton`, handler `terminalAction()` e visibilidade do item em `updatePermissions`, conforme `MANAGE_BIOMETRICS` + `RECORD_ATTENDANCE`.
- `src/test/java/br/com/wadahouse/NavigationUiTest.java`: verificação do item de menu (texto, ícone, visibilidade por papel), abertura da janela, restauração de janela minimizada, instância única e preservação da página atual.
- `src/test/java/br/com/wadahouse/StudentTerminalUiTest.java`: reabertura pela mesma janela, restauração após minimizar e manutenção do monitor ativo.
- `README.md` e `docs/phase4-4-automation-and-terminal.md`: referência ao novo acesso.
- `docs/phase4-4-1-delivery-report.md`: este relatório.

## 3. Funcionamento

- O item de menu chama `StudentTerminalWindow.show()` diretamente, o mesmo caminho usado pelo botão "Abrir terminal do aluno" do Dashboard.
- Janela já aberta: `show()` reexibe, desminimiza (`setIconified(false)`) e traz para frente (`toFront()`), sem criar outra Stage.
- Janela minimizada: é restaurada pelo mesmo método, mantendo tamanho, posição e maximização já aplicados.
- Janela fechada pelo usuário: a Stage é descartada no fechamento; a próxima abertura cria uma nova janela, como antes.
- `TerminalScreenPlacement` continua escolhendo o primeiro monitor secundário disponível e a maximização em múltiplos monitores permanece inalterada.
- O item não é um `ToggleButton`: abrir o terminal não troca a página em exibição, não descarta rascunhos da tela atual e não participa do grupo de navegação.
- Abrir, restaurar, minimizar ou fechar o terminal não chama `connect`, `stop` ou `pause` do `BiometricAttendanceMonitor`. O serviço automático e a reserva do leitor permanecem intactos.
- Logout e fechamento controlado da aplicação continuam fechando o terminal pelos caminhos existentes.

## 4. Permissões

O item só é exibido (e ajustado em `managed`) para usuários com `MANAGE_BIOMETRICS` e `RECORD_ATTENDANCE`, exatamente a exigência de `StudentTerminalWindow.show()`. O handler repete a verificação e informa em português quando o acesso é negado, sem alterar dados.

Com a matriz vigente, ADMIN e DEVELOPER visualizam o item; TEACHER e STUDENT não o visualizam, pois a fase 4.4 não ampliou papéis de professores. Contas com troca de senha obrigatória não visualizam o item, como as demais opções restritas.

## 5. Testes

Executados nesta entrega, todos aprovados:

| Verificação | Resultado |
| --- | --- |
| `./mvnw.cmd -B -DskipTests compile` | Compilação das 108 fontes concluída. |
| `./mvnw.cmd -B test '-Dtest=NavigationUiTest' '-Dwadahouse.uiTest=true'` | 1 teste, 0 falhas. Item presente, visível e com ícone para ADMIN/DEVELOPER; ausente para STUDENT e TEACHER; abertura da janela; instância única ao acionar novamente; restauração de janela minimizada; página atual preservada. |
| `./mvnw.cmd -B test '-Dtest=StudentTerminalUiTest' '-Dwadahouse.terminalUiTest=true'` | 1 teste, 0 falhas. Reabertura sem segunda instância, restauração após minimizar, mensagens do terminal e `monitor.running()` verdadeiro durante todo o ciclo. |
| `./mvnw.cmd -B verify` | 235 testes, 0 falhas, 0 erros, 12 JavaFX opt-in ignorados nessa invocação; JAR padrão gerado. |

A suíte geral não ativa os testes gráficos opt-in; navegação e terminal foram executados em invocações separadas, como exige o projeto. Os testes usam SQLite temporário e leitor mockado; nenhum hardware ou digital real foi utilizado.

Artefato: `target/wadahouse-0.1.0-SNAPSHOT.jar` (38.156.539 bytes, SHA-256 `97e7482298a8486ca84b278ba2823f75c964f6e35e8d25580ae95539725acbf6`), com `BOOT-INF/classes/fxml/main-window.fxml` contendo o item `nav-terminal`. Nome e identidade do executável preservados. O aplicativo não foi aberto para validação visual manual.

## 6. Limitações

- A restauração de janela minimizada foi verificada com uma Stage JavaFX real, mas sem validação em dois monitores físicos.
- A validação visual manual do menu com o aplicativo aberto não foi realizada nesta entrega; o item foi verificado pelo teste de navegação, que confere texto, ícone, visibilidade por papel e limites de layout nas resoluções já cobertas pelo teste.
- A validação física assistida do leitor permanece pendente, conforme a fase 4.4.
- Nenhum outro módulo, permissão ou fluxo foi alterado.
