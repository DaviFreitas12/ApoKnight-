# Cinza e Chumbo — Fase 1 (MVP Arena)

Protótipo jogável em Kotlin + Android Canvas compilável automaticamente via GitHub Actions.

## Como compilar o APK no GitHub
1. Extraia o conteúdo deste `.zip` na raiz do seu repositório Git.
2. Envie para a branch `main`:
   ```bash
   git init
   git branch -M main
   git add .
   git commit -m "Fase 1: Arena jogavel"
   git remote add origin https://github.com/SEU_USUARIO/SEU_REPOSITORIO.git
   git push -u origin main
   ```
3. Acesse a aba **Actions** no GitHub, aguarde o workflow **Build APK Debug** concluir e baixe o artefato `CinzaEChumbo-Fase1-Debug`.
