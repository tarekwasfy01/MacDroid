# MCP tools and sessions

## Connect a client

Over USB or wireless ADB, start the macOS sidecar with
`tools/cli/macdroid -s "$SERIAL" mcp-start macos` and check for `mcp=ready`.
The guest must have a working desktop session. Run the bridge as a stdio
process managed by the MCP client. The bridge expects JSON-RPC on stdin
and writes replies on stdout.

| Bridge option | Behavior |
| --- | --- |
| `--serial SERIAL` | Select the authorized Android device for ADB operations. |
| `--adb PATH` | Use a particular ADB executable. Also reads the `ADB` environment variable. |
| `--server ORIGIN` | Use paired HTTPS for guest requests. Use the paired token and certificate pin in the local environment. Android host tools still require ADB. |
| `--mcp-target macos` | Use the MAC desktop MCP explicitly. |
| `--mcp-target ios` | Use the iOS adapter. Check the installed firmware and panel first. |
| `--android-only` | Advertise Android ADB controls without starting or requiring macOS MCP. |
| `--command COMMAND` | Execute one macOS command in the connected guest and exit. |
| `--timeout-seconds N` | Set the one-shot timeout, default 60 seconds and range 1–1800. |
| `--arm64-test` | Compile and run the bridge's temporary ARM64 C probe, then exit. |

A local MCP client can configure a server with command
`/absolute/path/MacDroid/tools/cli/macdroid-mcp` and arguments
`["--serial","SERIAL","--mcp-target","macos"]`. For paired HTTPS replace
the serial pair with `["--server","https://PHONE_IP:8765"]` and pass the
pairing values through the client's protected environment.

Inspect `tools/list` after initialization. The active profile, platform and
selected endpoint determine availability. The stdio bridge adds tools
that may be absent from raw guest HTTP endpoints. Check each `tools/call`
result for `isError` and inspect text, image and exit status as appropriate.
An HTTP 200 confirms the transport response.

For example, after retrieving the root name with `list_allowed_roots`,
query project files in **Waffle Weather** using a read-only request.

```json
{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"list_directory","arguments":{"root":"computer","path":"Users/darwin/MacDroid/Waffle Weather","recursive":false}}}
```

## Tools supplied by the stdio bridge

Parentheses mark optional arguments. Inspect the live schema before write,
install or execution operations. Files named by `path` for install and
upload operations are on the host running the bridge.

| Tool | Arguments | Behavior |
| --- | --- | --- |
| `runner_targets` | none | List target boundaries. Android and iOS are separate from macOS. |
| `runner_execute` | `target`, `command`, (`as_root`, `timeout_seconds`) | Execute in Android, macOS or iOS. Android elevation requires an existing `su`. |
| `android_status` | none | Read host model, ABI, kernel, identity and storage. |
| `android_list_apps` | (`include_system`) | List third-party packages or all packages. |
| `android_launch_app` | `package` | Ask Android to launch an installed package. |
| `android_install_apk` | `path` | Install or update via ADB, subject to Android confirmation. |
| `android_uninstall_package` | `package` | Remove the named package and its data. |
| `android_run_binary` | `path`, (`arguments`, `as_root`, `timeout_seconds`) | Execute a compatible ARM64 ELF via ADB and clean up its temporary copy. |
| `android_screenshot` | none | Return an Android display image as PNG content. |
| `ios_mirrorcord_host` | `action` | Send `status`, `install` or `open` to the paired Mac bridge. |
| `ios_status` | none | Read iOS install, runtime and panel state. |
| `ios_install_ipa` | `path` | Transfer an IPA and invoke the installer UI. Verify its acceptance and launch separately. |
| `ios_run_as_root` | `command`, (`timeout_seconds`) | Attempt guest execution through the bundled loader. Firmware without `/bin/sh` cannot run this shell path. |
| `ios_screenshot` | none | Return an iOS panel frame as JPEG content. |
| `ios_store_screenshot` | none | Save a guest screenshot through the Mac screenshot path. Review the output dimensions. |
| `ios_tap` | `x`, `y` | Send normalized panel input between 0 and 1. |
| `ios_key` | `usage`, (`page`, `shift`, `control`, `alt`, `command`) | Send a keyboard or consumer HID press. |
| `macdroid_workflow_list` | none | List saved Android workflows. |
| `macdroid_workflow_status` | none | Read scheduler and workflow state. |
| `macdroid_workflow_save` | `workflow` | Save an Android workflow JSON object. |
| `macdroid_workflow_run` | `id` | Request a run of the saved workflow. |
| `macdroid_workflow_log` | `id` | Read its log. |
| `macdroid_workflow_history` | `id` | Read the recorded runs. |
| `macdroid_workflow_cancel` | `id` | Request cancellation of an active run. |
| `macdroid_workflow_delete` | `id` | Delete the saved definition. |

## Tools supplied by the raw iOS endpoint

The raw `/ios-mcp` endpoint advertises `ios_status`, `ios_run_as_root`,
`ios_screenshot`, `ios_store_screenshot`, `ios_tap`, `ios_key` and
`ios_install_staged_ipa`. The latter accepts `transfer_id` from an IPA
already uploaded to `PUT /ios-ipa/ID`. The raw screenshot save action
requires the Mac-side receiver on ADB reverse port 18769. The CLI
`ios-store-screenshot` fetches the image and invokes the resize helper
locally, so its save path does not need the receiver service. Both save
a 1290 × 2796 JPEG or its landscape counterpart on the Mac Desktop.

## Upstream macOS sidecar catalog

This table catalogs the vendored implementation. Some upstream features
depend on platform or configuration. In particular persistent hidden
`cmd.exe` sessions and WebView2 workers are Windows features. Use MacDroid
`terminal` for an interactive macOS PTY and the MacDroid job queue for Xcode.
The live server's `tools/list` remains authoritative. Shell commands run
with the service user's permissions, including access outside roots when
the shell itself permits it.

| Tool | Purpose |
| --- | --- |
| `affected_tests` | Use changed filenames and indexed code symbols to rank test files likely affected by the current edits, reducing unnecessary test runs. |
| `agent_bus_bootstrap` | Return the upstream file-based coordination protocol. |
| `agent_job_create` | Create a file-based multi-agent job under .mcp-agents with independent task text files and a worker instruction. Other ChatGPT chats can claim tasks and submit results through MCP without browser scraping. |
| `agent_job_results` | Collect all completed worker result files and optionally merge them into merged.txt for the main ChatGPT. |
| `agent_job_status` | Show pending, working, complete and failed worker tasks in a multi-chat job. |
| `agent_jobs_list` | List recent file-based multi-chat jobs and their status counts. |
| `agent_task_claim` | Atomically claim the next pending task from a file-based agent job. Stale worker claims can be automatically released. |
| `agent_task_heartbeat` | Refresh a worker claim while a ChatGPT worker is still handling its task. |
| `agent_task_submit` | Write a worker result into the job mailbox and mark the claimed task complete or failed. |
| `agent_worker_start` | Claim or open the worker assignment for a job. |
| `agent_workers_collect` | Collect completed worker outputs. |
| `agent_workers_launch` | Launch preassigned workers for an upstream job using its configured backend. |
| `agent_workers_status` | Inspect job worker states. |
| `api_agents_parallel` | OPTIONAL/BILLED: run independent OpenAI Responses API tasks concurrently and return their outputs. Requires separately billed API access and must be enabled in config. |
| `api_agents_run_job` | OPTIONAL/BILLED: run the pending tasks of a file-based agent job through the OpenAI Responses API in parallel and write the outputs back into the same job mailbox. |
| `apply_and_validate` | Apply a multi-file patch set, run build/test or supplied validation commands, and optionally roll back automatically when validation fails. |
| `apply_patch_set` | Apply a batch of write, replace and mkdir operations without repeated MCP roundtrips. |
| `batch_tools` | Run multiple MCP tool operations in one request, sequentially or concurrently. Nested batch_tools calls are rejected. |
| `build_fix_context` | Build a project and return structured compiler errors plus nearby source lines for the first failing files. |
| `build_project` | Auto-detect and build .NET, Go, Node, Rust or CMake projects and return structured compiler diagnostics instead of a huge raw log. |
| `candidate_parallel_validate` | Create isolated temporary Git worktrees for up to 8 candidate patch sets, apply each candidate, run validation concurrently with Go goroutines, and recommend a successful candidate without modifying the original workspace. |
| `coding_job_create` | Create 2-8 concrete, non-overlapping implementation/validation tasks for one coding goal and seed them with a local project snapshot. Tasks are designed for real workspace changes, not advisory scouting. Main chat should normally use coding_parallel_start instead so job creation and launch happen together. |
| `coding_parallel_start` | Create and launch an upstream coding job when a supported backend is available. |
| `copy_path` | Copy a file or directory between allowed roots. Destination root must be read-write. |
| `create_directory` | Create a directory (including parents) inside a read-write root. |
| `delete_path` | Delete a path only when the global delete permission is explicitly enabled. Disabled by default. |
| `find_references` | Find word-level references to a symbol across indexed text and return compact line snippets. |
| `find_symbol` | Find indexed classes, interfaces, structs, records, methods and functions without reading entire source files. |
| `get_context` | Fetch definitions, source slices, references, related files and related tests for a symbol in one roundtrip. Uses the lightweight RAM code index rather than downloading whole files. |
| `git_status_diff` | Return compact Git status, diff stat and diff for a project in one call. |
| `list_allowed_roots` | List the explicitly configured filesystem roots and whether each is read-only or read-write. |
| `list_directory` | List entries in a directory inside an allowed root. Use this to inspect project structure before reading or editing files. |
| `move_path` | Move/rename a file or directory between allowed roots. This removes the source as part of the move and requires copy_move permission. |
| `parallel_checks` | Run independent validation commands concurrently using Go goroutines and return ordered structured results. |
| `project_search_and_read` | Search the indexed project and read the highest-ranking source files in parallel in one MCP roundtrip. |
| `project_snapshot` | Return project type, key files, RAM-index stats, suggested build/test commands and compact Git status/diff in one call. |
| `read_file` | Read a file inside an allowed root as UTF-8 text or base64. Reads are size-limited by server policy. |
| `read_files` | Read up to 64 files concurrently in one call. |
| `read_symbol` | Read only the source region belonging to a named indexed symbol instead of transferring the whole file. |
| `replace_many` | Apply exact replacements across multiple files as one transaction. If preparation or a write fails, already-written files are restored. |
| `replace_text` | Replace exact text in a UTF-8 file inside a read-write root. Fails if old_text is absent. Backups can be enabled in config. |
| `run_command` | Run a shell command with working directory inside an allowed root. HIGH RISK: shell commands are not sandboxed and can access outside roots. Disabled by default. |
| `run_tests` | Auto-detect and run project tests with structured diagnostics. |
| `search_files` | Search filenames/relative paths and optionally UTF-8 text contents inside an allowed root. Results are capped. |
| `shell_session_exec` | Execute a command in an existing persistent shell session and wait for a private completion marker. |
| `shell_session_start` | Start a persistent hidden cmd.exe session in a workspace so repeated commands avoid process startup overhead. |
| `shell_session_stop` | Stop a persistent local command session. |
| `smart_search` | Search the RAM workspace index by path, content and symbol relevance. Faster than repeated filesystem scans for source-heavy projects. |
| `stat_path` | Read metadata for one file or directory inside an allowed root. |
| `workspace_changes_since` | Return only added, modified and deleted indexed files since a workspace session baseline. |
| `workspace_index` | Build or refresh the in-memory source index using parallel workers. The index caches hashes, searchable text and lightweight code symbols and is invalidated by filesystem change notifications. |
| `workspace_session_open` | Capture a hash baseline for a workspace or subdirectory so later calls can request only changes. |
| `write_file` | Create or overwrite a UTF-8 text file inside a read-write root. Existing files require overwrite=true. Backups can be enabled in config. |
| `write_files` | Create or overwrite multiple text files in one roundtrip. |

See the [vendored tool schemas](../../upstream/local-workspace-mcp/tools.go) for field definitions and [the transport reference](transport-api.md) for wire routing.
