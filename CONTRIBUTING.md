# Contributing to DevelopersHub

Thanks for helping out. This is a small project, so a bit of process goes a long way.

## Before you start

- **Pick an issue and comment on it.** Say what you plan to do. It avoids two people writing the same thing, and it lets us agree on the approach before you spend an evening on it.
- **Ask first if the issue is vague or large.** A short conversation up front is cheaper than a pull request that needs rewriting.

## Branches and pull requests

- **One issue, one pull request.** Keep it focused — a reviewer should be able to understand the change without reading three other issues.
- **Branch from `main`**, and name it after what you are doing:
  - `feat/short-description` for something new
  - `fix/short-description` for a bug fix
- **Never push to `main`.** It is protected, and direct pushes bypass review. Work on a branch and open a pull request.
- **Write one-line commit messages** in the conventional format:

  ```
  feat: add tag filter to the saved list
  fix: stop the search box losing focus on submit
  docs: explain how to run the backend locally
  ```

  Common prefixes: `feat`, `fix`, `docs`, `test`, `refactor`, `chore`, `build`, `ci`.

## Before you open the pull request

- [ ] The CI checks are green on your branch.
- [ ] It has been reviewed and the review comments are resolved.
- [ ] You have tested your change yourself, not just locally in your head.
- [ ] The pull request description says what changed and how to verify it.

We use the pull request template, so you will get a checklist. Fill it in honestly — "how to test" should be steps someone else can follow.

## About AI-assisted code

**Using AI to help write code is fine.** What is not fine is submitting code you do not understand.

- You need to be able to explain every line you submit.
- You need to have run it, seen it work, and checked the parts that could break.
- If you cannot explain a piece of code, do not submit it — ask for help or leave it out.

Reviewers may ask you to explain any part of your diff. That is normal, not a judgement.

## The frontend is plain JavaScript

The React app in `frontend/` is written in **plain JavaScript (`.jsx`), not TypeScript**. Please keep it that way for now — we will not be adding TypeScript to existing files as part of a feature pull request.

```jsx
// Yes, this is the convention
export default function OpportunityCard({ opportunity }) {
  return <article>{opportunity.title}</article>
}
```

## Getting set up

The [README](README.md#local-development) has the full setup. The short version:

```bash
# Everything in Docker (database + API + web)
docker compose up --build

# Or run the API on your own JDK
docker compose up -d db
cd backend && ./mvnw spring-boot:run
```

You will need **JDK 21 or newer**, **Node.js 20 or newer**, and **Docker**.

## Tests

Run the tests that cover your change before you push:

```bash
# Backend
cd backend
./mvnw test                # fast unit tests, no database needed
./mvnw verify              # everything, needs the database running

# Frontend
cd frontend
npm run lint -- --max-warnings 0
npm test
npm run build
```

If your change touches the UI, add a screenshot to the pull request.

## Reporting bugs

Open an issue using the **Bug report** template. Include the steps to reproduce it, what you expected, and what happened instead. A screenshot or a console error helps a lot.

## Code of conduct

Be decent to each other. Assume good intent, review the code and not the person, and remember that someone reading your comment is a student trying to learn.

## License

Contributions are accepted under the [MIT License](LICENSE).
