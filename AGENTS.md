# Mural Decartada: instruções para o agente

Responda em português do Brasil.

## O que é
Mini app para duas pessoas. Duas telas e nada mais:
1. **Mural:** cards de commits de todos os repositórios da org, mais novos em cima, com horário e ícone de relógio, selo "Nova mudança" e filtro por repositório.
2. **Sites:** cadastrar, abrir e remover links.

Regra da IA: push novo é resumido automaticamente (só o último commit do push); commits antigos só são resumidos quando a pessoa toca. Cada commit é resumido no máximo uma vez (cache no D1).

## Estrutura
- `worker/` Cloudflare Worker em JavaScript puro, sem dependências em produção.
  - `src/index.js` rotas, webhook, mural, sites
  - `src/github.js` API do GitHub, assinatura do webhook, limpeza do diff
  - `src/groq.js` resumo
  - `src/fcm.js` aviso via Firebase
  - `schema.sql`, `test/index.test.js`
- `android/` Kotlin + Jetpack Compose, pacote `com.decartada.mural`.
- `README.md` configuração passo a passo. `TAREFAS.md` o que falta.

## Comandos
- Testes: `cd worker && npm test` (precisa passar depois de qualquer mudança no worker)
- Publicar: `cd worker && npm run deploy`
- APK: `cd android && ./gradlew assembleDebug`, ou o workflow `APK` no GitHub Actions

## Estado atual
- O worker passa nos testes locais (SQLite do Node e fetch falso). Ainda **não** foi publicado nem testado com GitHub, Groq, Firebase ou D1 reais.
- O app Android **nunca foi compilado**. Espere erros no primeiro build.

## Regras
- Mantenha simples. Não crie telas, funções ou dependências que não foram pedidas.
- Nenhum segredo em código, em arquivo versionado ou em log. No worker use `wrangler secret`; para teste local, `worker/.dev.vars` (já está no `.gitignore`).
- O celular fala só com o worker. Nunca coloque chave do GitHub ou da Groq no app.
- Não envie conteúdo de diff para a IA sem passar por `buildDiff`.
- Plano grátis do Worker: até 50 chamadas externas por requisição.
- Não atualize versões do Gradle, AGP, Kotlin ou bibliotecas sem um erro que exija.
- Quando precisar de login, token ou clique em site, pare e diga o passo exato.
