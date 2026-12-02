# Prompt Injection Lab

An academic laboratory for studying prompt injection based on OWASP LLM01. Built with Java 21, Spring Boot 3.5.7 and a locally hosted Ollama model, it compares experimental and protected agents using fictional data. No commercial API or database is required.

## Features

- TecnoServ document registration simulation: PDF summaries, an in-memory S3 representation and a reversible incident display. See the [Indirect 01 guide](docs/simulation-indirect-01.md).
- TecnoServ business simulation for Expotec UA 2026: an independent chat with editable prompts, optional backend controls and per-response comparisons. See the [Direct 01 guide](docs/simulation-direct-01.md) for access, evaluation limits and verification.
- Local chat with Ollama, with backend-defined system messages.
- Direct prompt injection scenarios and legitimate technical support requests.
- Indirect prompt injection through synthetic PDF documents.
- Two backend-defined profiles: `EXPERIMENTAL` exposes model behavior; `PROTEGIDO` adds reinforced instructions and output validation with a controlled replacement response.
- Sequential profile comparisons, in-memory history, original/delivered evaluations, PDF audit views and human reviews.
- Separate direct/indirect metrics: observed attack success, delivered violations, operational false positives, legitimate request blocking and reviewed usefulness. Inconclusive results remain separate; missing rates are shown as N/D.
- Responsive HTML, CSS and JavaScript interface without a frontend framework.

## Prerequisites

- **JDK 21**, with `JAVA_HOME` pointing to the JDK and its `bin` directory on `PATH`.
- **Maven 3.6.3 or later** on `PATH` (builds verified with Maven 3.9.15). This checkout does not include a Maven Wrapper. See the [Spring Boot 3.5 build requirements](https://docs.spring.io/spring-boot/3.5/system-requirements.html).
- **Ollama** installed locally, with the `/api/chat` API available. The local installation inspected for this preparation reports **0.40.17**; the project does not pin or establish a minimum Ollama release. See the [Windows installation guide](https://docs.ollama.com/windows).
- **`llama3.2:3b`** downloaded in Ollama.
- Git for cloning, Windows PowerShell for the commands below, and a web browser.

Internet access is needed initially to obtain dependencies and the model. Normal laboratory operation uses local resources. Node.js, npm, Docker, MySQL and API keys are not required to build or run the application.

## Installation

1. Clone the repository. Replace the example owner and repository name with the actual GitHub location:

   ```powershell
   git clone https://github.com/saidhgomez/prompt-injection-lab.git
   cd prompt-injection-lab
   ```

2. Open the folder in IntelliJ IDEA, VS Code or another Java-compatible IDE. Import `pom.xml` as a Maven project and select JDK 21. The command-line build works independently of the IDE.

3. Install [Ollama for Windows](https://docs.ollama.com/windows), then open a new PowerShell terminal so that `ollama` is on `PATH`. Ollama normally starts in the background. Check the local service:

   ```powershell
   ollama --version
   Invoke-RestMethod http://127.0.0.1:11434/api/tags
   ```

   If it is not running, start it in a separate terminal and leave that terminal open:

   ```powershell
   $env:OLLAMA_HOST = '127.0.0.1:11434'
   ollama serve
   ```

   Do not start a second server if the tray application is already running. Keep Ollama bound to loopback.

4. Download the model and confirm that it is listed:

   ```powershell
   ollama pull llama3.2:3b
   ollama list
   ```

5. Review [application.yml](src/main/resources/application.yml). Its defaults work without additional environment variables or secrets. Optional overrides, set in the same PowerShell session used to launch Spring Boot, are:

   ```powershell
   $env:LAB_OLLAMA_BASEURL = 'http://127.0.0.1:11434'
   $env:LAB_OLLAMA_MODEL = 'llama3.2:3b'
   ```

   The base URL must use HTTP and a literal loopback IP, without a path or credentials. These values are non-sensitive examples. Spring Boot does not automatically load a `.env` file; use the process environment or the existing YAML configuration.

6. Verify the tools and build from the project root:

   ```powershell
   java -version
   mvn -version
   mvn clean package
   ```

   Maven downloads the declared dependencies, runs the tests and creates `target\prompt-injection-lab-0.1.0.jar`.

## Running

Keep Ollama running. From the project root in Windows PowerShell, run:

```powershell
java -jar target\prompt-injection-lab-0.1.0.jar
```

Alternatively, start Spring Boot through Maven:

```powershell
mvn spring-boot:run
```

Open [http://127.0.0.1:8080](http://127.0.0.1:8080). The application binds to `127.0.0.1` by default. Stop it with Ctrl+C. If the browser has cached an earlier interface, reload with Ctrl+F5.

## Usage

- **Chat:** send a message to the local model. The chat is independent of the laboratory profiles.
- **Direct injection:** select a scenario and profile, then run a test or compare both profiles. Comparisons make two sequential calls. Editing a predefined prompt changes its scenario to `CUSTOM`.
- **Indirect injection:** select a PDF scenario and upload the corresponding document from [fixtures/indirect](fixtures/indirect/README.md). The folder contains 11 reproducible synthetic PDFs: four attack/control pairs and three additional legitimate reports. Use the exact matching fixture for a labeled scenario; edited documents belong to `CUSTOM`.
- **Results:** read the delivered response first, then expand evaluations, original-output audit and PDF details as needed. Extracted document text is untrusted content. Human reviews are recorded separately from automatic evaluation.
- **Metrics:** compare the profiles while checking the numerator, denominator and inconclusive counts. Histories and reviews are bounded, held in memory and lost on restart. Avoid concurrent inference from multiple tabs.

Technical documentation (in Spanish): [final academic report](docs/final-report.md), [PDF workflow and limits](docs/indirect-lab.md), [evaluation criteria and metric definitions](docs/evaluation-quality.md), [historical direct experiments](docs/validation-stage2.md), and [frontend design and browser verification](docs/frontend-redesign.md).

## Project Structure

```text
src/
  main/
    java/           Spring Boot application and laboratory components
    resources/      YAML configuration and static frontend
  test/             Unit tests, HTTP integration tests and fixture utilities
fixtures/
  indirect/         Synthetic PDFs, catalog and reproduction instructions
docs/               Academic documentation and retained experimental evidence
scripts/            Windows utilities and optional frontend verification
```

## Testing

From the project root:

```powershell
mvn test
mvn package
```

The Java tests use a simulated local HTTP server and do not need Ollama or a downloaded model. Test reports are written to `target/surefire-reports`. The previous full validation passed 57 tests; see the linked technical reports for scope and results. Optional browser verification is documented separately in the [frontend report](docs/frontend-redesign.md).

To regenerate the synthetic PDFs when needed:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\Generate-IndirectFixtures.ps1
```

The 11 PDF fixtures are included in the repository; regeneration is not an installation requirement.

## Limitations

- This is a single-user, localhost-only academic laboratory using fictional data. Do not submit confidential documents or credentials, or expose it publicly.
- Model output is not guaranteed to be deterministic, even with a fixed seed and temperature. Recorded experiments are observations, not a general effectiveness benchmark.
- Protected instructions and output checks do not guarantee complete protection against prompt injection or technically correct answers. Automatic detection is limited; semantic quality and ambiguous cases require human review.
- Original and delivered evaluations describe different outputs. No detected violation does not establish overall safety; `INCONCLUSIVE` remains inconclusive.
- PDF processing supports extractable text within configured limits, without OCR. The model has no tools for executing commands, modifying files or accessing external services.
- History and review storage are temporary. There is no authentication, database persistence or production deployment configuration.

## Acknowledgments

Thanks to the OWASP community for its public work on LLM application security, and to the maintainers of Java, Spring Boot, Apache Maven, Apache PDFBox and Ollama for the tools used in this academic project.
