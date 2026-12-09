# Mural Decartada

App Android com duas telas: **Mural** (commits de todos os repositórios da org, com resumo por IA e filtro por repositório) e **Sites** (cadastro de links).

```
push no GitHub ──webhook da org──► Worker (Cloudflare) ──► Groq (resumo)
                                        │        └──────► Firebase (aviso)
                                   banco D1 ◄──── app Android
```

- Um único webhook na organização cobre todos os repositórios, inclusive os novos.
- As chaves do GitHub e da Groq ficam só no Worker, nunca no celular.
- Push novo: o último commit já chega resumido. Commits antigos: a IA só roda quando você toca.
- Na primeira abertura entram os 5 últimos commits de cada um dos 20 repositórios mais recentes.
- Tocando num repositório, o histórico completo da branch principal vem em páginas de 20.

## Antes de começar

- Node 22.13 ou mais novo no computador.
- Ser **owner** da organização (para criar o webhook).
- Contas grátis: [Cloudflare](https://dash.cloudflare.com/sign-up), [Groq](https://console.groq.com) e, para os avisos, [Firebase](https://console.firebase.google.com).
- Confira o nome exato da org em `github.com/NOME` e ajuste `GITHUB_ORG` em `worker/wrangler.toml`.

## 1. Chaves

1. **GitHub:** Settings (do seu usuário) → Developer settings → Fine-grained tokens → Generate.
   Resource owner: a organização. Repository access: **All repositories**. Permissions → Repository → **Contents: Read-only**.
2. **Groq:** em <https://console.groq.com/keys>, crie uma chave.
3. **Duas senhas suas** (rode duas vezes e anote): uma é o `APP_KEY`, outra o `GITHUB_WEBHOOK_SECRET`.
   ```bash
   node -e "console.log(require('crypto').randomBytes(24).toString('hex'))"
   ```
4. **Firebase (aviso de freelas):** console do Firebase → Configurações do projeto → Contas de serviço → **Gerar nova chave privada**. Guarde o JSON; ele vira o segredo abaixo.
   ```bash
   npx wrangler secret put FIREBASE_SERVICE_ACCOUNT   # cole o JSON inteiro
   ```
   O Worker confere o Gist de freelas a cada 3 horas e avisa o tópico `freelas`. Sem esse segredo, o cron só registra um erro no log.

## 2. Servidor

```bash
cd worker
npm install
npm test
npx wrangler login
npx wrangler d1 create mural      # copie o database_id para o wrangler.toml
npm run db:init
npm run deploy                    # anote o endereço https://....workers.dev
npx wrangler secret put GITHUB_TOKEN
npx wrangler secret put GROQ_API_KEY
npx wrangler secret put APP_KEY
npx wrangler secret put GITHUB_WEBHOOK_SECRET
```

Se o `d1 create` oferecer escrever no `wrangler.toml`, deixe **um só** bloco `[[d1_databases]]`, com `binding = "DB"`.

Teste (troque o endereço e a chave):

```bash
curl -H "Authorization: Bearer SEU_APP_KEY" https://SEU-ENDERECO.workers.dev/api/feed
```

## 3. Webhook da organização

`github.com/organizations/NOME-DA-ORG/settings/hooks` → **Add webhook**

| Campo | Valor |
|---|---|
| Payload URL | `https://SEU-ENDERECO.workers.dev/webhook` |
| Content type | `application/json` |
| Secret | o mesmo `GITHUB_WEBHOOK_SECRET` |
| Events | Just the push event |

## 4. App no celular

1. Crie um repositório **privado** na org e suba este projeto inteiro.
2. Aba **Actions** → **APK** → **Run workflow**.
3. Baixe o artefato `mural-apk`, descompacte e instale o `app-debug.apk`.
4. Na primeira abertura, informe o endereço do Worker e o `APP_KEY`.

Compilando no computador (com Android Studio instalado): `cd android && ./gradlew assembleDebug`.

**Atenção na instalação**

- Desde 30/09/2026 o Brasil está entre os primeiros países com a verificação de desenvolvedor do Google. Se o celular bloquear o APK, dá para instalar por `adb` ou pelo "fluxo avançado" do Android; há também uma conta gratuita de distribuição limitada para uso pessoal. Veja <https://developer.android.com/developer-verification>.
- Cada build no GitHub Actions usa uma assinatura nova. Para atualizar, desinstale a versão anterior (e informe endereço e chave de novo), ou faça a tarefa de assinatura fixa em `TAREFAS.md`.

## 5. Avisos no celular (Firebase)

1. No Firebase, crie um projeto e adicione um app **Android** com o pacote `com.decartada.mural`.
2. Baixe o `google-services.json`, coloque em `android/app/` e faça commit (repositório privado).
3. Project settings → **Service accounts** → Generate new private key. Esse arquivo é secreto: **não** coloque no repositório.
4. Envie para o Worker e depois apague o arquivo:
   ```bash
   cd worker
   npx wrangler secret put FCM_SERVICE_ACCOUNT < /caminho/chave.json
   # PowerShell: Get-Content C:\caminho\chave.json -Raw | npx wrangler secret put FCM_SERVICE_ACCOUNT
   ```
5. Gere o APK de novo, instale, aceite as notificações e faça um push de teste.

Sem esse passo o app funciona; só não chega aviso.

## Limites e privacidade

- **Groq grátis** (`openai/gpt-oss-20b`): a documentação lista 30 pedidos/min, 1.000/dia, 8 mil tokens/min e 200 mil tokens/dia. Pelo tamanho do diff enviado, a estimativa é de algo perto de 80 resumos por dia. Os limites mudam: confira em <https://console.groq.com/settings/limits>.
- **O diff vai para a Groq**, mesmo de repositório privado. Arquivos como `.env` e chaves, e tokens em formatos comuns, são removidos antes, mas esse filtro não pega tudo.
- Quem tiver o `APP_KEY` vê os commits e mexe na lista de sites. Não compartilhe a chave nem o APK.

## Problemas comuns

| Sintoma | O que olhar |
|---|---|
| "Chave do app inválida" | `APP_KEY` digitado no app |
| "GitHub respondeu 401/403/404" | token, permissão Contents, nome da org, aprovação do token pela org |
| "Groq respondeu 404" | modelo desligado: troque `GROQ_MODEL` no `wrangler.toml` |
| Push não aparece | Webhook → Recent Deliveries (deve responder 200 ou 202) |
| Outros erros | `npx wrangler tail` mostra o log ao vivo |
