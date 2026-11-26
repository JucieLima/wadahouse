# Diretrizes visuais adotadas — WadaHouse

A referência é o conjunto Stitch entregue para Minha conta (`screen 1–5.png`,
`code 1–5.html` e `DESIGN 1.md`). Os protótipos orientam hierarquia, cartões,
estados e interação. Seus textos, métricas, verificações e integrações são exemplos,
não funcionalidades existentes. O estilo foi adaptado ao JavaFX e à navegação atual.

| Elemento | Decisão aplicada |
| --- | --- |
| Navegação | Barra lateral existente, azul `#142238`; sem reorganizar módulos |
| Fundo | Cinza claro `#f3f5f9` |
| Cartões | Branco, borda `#e0e5ed`, raio 12, preenchimento 24 |
| Ação principal | Verde-petróleo `#006a65`, texto branco; hover `#00544f` |
| Texto | Títulos `#17243a`; secundário `#475569` |
| Erro | Texto `#a51620`, fundo `#fff1f2`, mensagem e foco no campo |
| Sucesso | Texto `#006748`, fundo `#ecfdf5`, descrição após confirmação |
| Tipografia | Segoe UI / Noto Sans já utilizadas; sem baixar Inter remotamente |
| Escala | Título de perfil 23; seções 18; campos 14; ajuda 12 px |
| Espaçamento | Seções 18, cartões 24, colunas 20, campos 16 px |
| Formulários | Duas colunas; uma coluna quando a área da página tem menos de 760 px |

Os seletores `.account-*` em `css/theme.css` limitam a mudança ao perfil. Evitar
estilos inline e a criação de telas completas em Java. Estados condicionais alteram
`visible` e `managed` juntos. A posição responsiva muda apenas as restrições dos
GridPanes declarados no FXML. Os botões ficam no fluxo da rolagem, sem cobrir campos.

`PasswordInput` e `PhoneInput` são componentes com estrutura em FXML. As máscaras
ficam declaradas nos próprios arquivos: CEP `#####-###`, celular `(##) #####-####`,
fixo `(##) ####-####`. Outro formato/internacional usa campo livre com validação
de 7–15 dígitos, para preservar compatibilidade. Não instalar máscaras no controller.

Interações: iniciar por Dados pessoais; a troca obrigatória de senha abre Segurança
e libera Dados pessoais após sucesso. Salvar e Cancelar têm escopos distintos da
troca de senha. Sair com alterações oferece permanecer, descartar ou salvar e sair;
campos de senha pendentes precisam ser concluídos ou limpos antes deste último.
Não reproduzir indicadores de força com requisitos diferentes da política vigente.

Manter rótulos, foco de teclado e mensagens textuais junto aos campos. Resumos de
erro devem permitir alcançar o primeiro campo inválido. Não esconder erros atrás
de botões desativados. Uma tarefa em andamento bloqueia ações concorrentes e tem
indicador de carregamento. Confirmar resultados somente após a operação terminar.

Nas próximas telas, revisar hierarquia, contexto das ações, convenções de desktop,
estados completos, proteção de edições e resolução disponível antes da entrega.


## Configurações da Academia

`academy-settings.fxml` reutiliza cartões, máscaras, telefone, tipografia e cores
de Minha conta. A identidade aparece no topo, seguida de identificação, endereço,
contatos e dois cartões para funcionamento/preferências. O resumo é sempre uma
prévia, identificado por texto; a data de atualização refere-se ao último commit.

Os erros são progressivos após concluir a edição; ao salvar, o formulário inteiro
é validado, com contagem real por seção e atalho ao primeiro erro. Salvar permanece
acionável quando há um rascunho inválido, para que o usuário possa descobrir os
erros. O rodapé acompanha a rolagem e não cobre campos. Abaixo de 760 px úteis,
os grids ficam com uma coluna; os horários também se reorganizam conforme a
largura do próprio cartão. Os seletores `.academy-*` complementam o tema sem
alterar outras telas. Não copiar marcadores de matriz, sincronização, certificados
ou estados de hardware dos HTMLs de referência.


## Dashboard operacional V1

A referência `design/dashboard/screen.png` orienta cartões, atalhos, gráfico,
agenda lateral e distribuição por faixa. O tema usa seletores `.dashboard-*`,
cartões de 20 px de preenchimento, bordas discretas, números de KPI de 36 px e
cores de faixa acompanhadas de nome, quantidade e percentual textual.

Atalhos e KPIs usam quatro colunas a partir de 980 px úteis, duas entre 620 e
979 px e uma abaixo disso. Gráfico/faixas e coluna lateral ficam lado a lado a
partir de 900 px úteis; abaixo, empilham. O cabeçalho também se reorganiza em
uma coluna. O aluno possui uma composição pessoal, com seções não autorizadas
fora do layout, sem indicadores zerados como substitutos de restrição de acesso.

A agenda tem rolagem própria e usa estados reais com texto; o painel tem rolagem
vertical externa. O gráfico traça dados reais e lacunas, sem curva ilustrativa
nem linha de meta incompatível com contagens absolutas. Nenhum dado é anunciado
como disponível após erro: os indicadores ficam ocultos até uma leitura válida.

## Monitor de frequência biométrica

O monitor usa os cartões, cores e fonte locais, sem protótipo específico aprovado.
O resultado textual tem 28 px e o nome 24 px; detalhes técnicos do leitor ficam
recolhidos na área administrativa. Botões do ciclo de vida usam FlowPane, com
rolagem vertical externa e seleção de aula na própria página. Estados e recusas
sempre possuem texto, sem depender de cor. Consulte o guia da fase 4.3 para validação.

## Automação e terminal — fase 4.4

O Dashboard recebe um cartão operacional com estado textual do leitor, notificações, acesso direto à gestão da aula e atribuição de identificações pendentes. A justificativa em edição impede descarte silencioso na navegação. Atualizações de leitura não bloqueiam a troca de página.

O terminal usa FXML próprio, fundo cinza, texto azul/verde-petróleo e tipografia local. Não há modalidade nem controles acadêmicos no visor do aluno. Resultados confirmados são apresentados em ordem, com retorno à espera; indisponibilidade sempre possui texto. A Stage acompanha as áreas visuais dos monitores, sem modo exclusivo de tela cheia.
