// generated from src/shared/schemas.ts + src/shared/console-protocol.ts - DO NOT EDIT.
// Regenerate: bun scripts/codegen-kotlin.ts
// Decode with ignoreUnknownKeys = true. Enum-like fields are open Strings, so a console
// tolerates values newer than its build.
//
// Each nullable field states how it encodes: a required one always writes its null, an optional
// one never does, since zod .optional() rejects an explicit null and .nullable() rejects absence.
// No Json setting may decide it, so never set explicitNulls. Required consts become parameters.
//
@file:Suppress("unused")
@file:OptIn(ExperimentalSerializationApi::class)

package com.atelier_nyaarium.switchboard.proto

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A sealed list; only its walk reads it. */
@RequiresOptIn(level = RequiresOptIn.Level.ERROR, message = "Read through the walk")
@kotlin.annotation.Target(AnnotationTarget.PROPERTY)
annotation class OpensWalk

object Protocol {
	const val CONSOLE_PROTOCOL_VERSION: Int = 3
	const val CONSOLE_ANSWER_WAIT_MS: Long = 35000L
	const val CREATE_SESSION_BOUND_MS: Long = 25000L
	const val FEDERATION_PROTOCOL_FLOOR: Int = 6
	const val FEDERATION_PROTOCOL_VERSION: Int = 6
	const val MAX_HISTORY_COMMITS: Int = 200
	const val DEVICE_MAX_RULES: Int = 32

	object Wire {
		const val ROUTER_PATH_CONSOLE: String = "/console"
		const val ROUTER_PATH_HEALTH: String = "/health"
		const val ROUTER_PATH_INGEST: String = "/ingest"
		const val ROUTER_PATH_DEVICE_APPROVAL: String = "/device-approval"
		const val ROUTER_PATH_GATEWAY_BOOTSTRAP: String = "/gateway-bootstrap"
		const val ROUTER_PATH_GATEWAY: String = "/gateway"
		const val ROUTER_PATH_ROOT: String = "/"
		const val CONSOLE_TOKEN_HEADER: String = "x-console-bridge-token"
		const val BEARER_PREFIX: String = "Bearer "
		const val OWNER_OP_DELIVER: String = "deliver"
		const val OWNER_OP_CONSUMER_REGISTER: String = "consumer_register"
		const val OWNER_OP_INBOX_READ: String = "inbox_read"
		const val OWNER_OP_INBOX_ADVANCE: String = "inbox_advance"
		const val OWNER_OP_OP_RESULT: String = "op_result"
		const val OWNER_OP_HELLO: String = "hello"
		const val OWNER_OP_BLOB_FETCH: String = "blob_fetch"
		const val OWNER_OP_GATEWAY_VALUE: String = "gateway_value"
		const val OWNER_OP_PLANES_READ: String = "planes_read"
		const val OWNER_OP_REPORT_READ: String = "report_read"
		const val OWNER_OP_KEY_REQUEST: String = "key_request"
		const val OWNER_OP_KEY_GRANT: String = "key_grant"
		const val OWNER_OP_KEY_RECEIPT: String = "key_receipt"
		const val OWNER_OP_KEY_RECEIPTS_READ: String = "key_receipts_read"
		const val OWNER_OP_BOARD_READ: String = "board_read"
		const val OWNER_OP_BOARD_WRITE: String = "board_write"
		const val OWNER_OP_PRESENCE_READ: String = "presence_read"
		const val OWNER_OP_SCHEDULE_SEND: String = "schedule_send"
		const val OWNER_OP_CAPABILITIES_READ: String = "capabilities_read"
		const val OWNER_OP_CURSOR_TRANSLATE: String = "cursor_translate"
		const val OWNER_OP_CAPABILITIES_REPORT: String = "capabilities_report"
		const val OWNER_OP_READ_ANCHORS_READ: String = "read_anchors_read"
		const val OWNER_OP_PRESENCE_READ_FRIEND: String = "presence_read_friend"
		const val OWNER_OP_SCHEDULE_CANCEL: String = "schedule_cancel"
		const val OWNER_OP_SCHEDULE_LIST: String = "schedule_list"
		const val OWNER_OP_CROSS_DOMAIN_SHARE: String = "cross_domain_share"
		const val OWNER_OP_CROSS_DOMAIN_UNSHARE: String = "cross_domain_unshare"
		const val OWNER_OP_CROSS_DOMAIN_UNLINK: String = "cross_domain_unlink"
		const val OWNER_OP_CROSS_DOMAIN_LIST_SHARES: String = "cross_domain_list_shares"
		const val OWNER_OP_VAULT_LIST: String = "vault_list"
		const val OWNER_OP_VAULT_PUT: String = "vault_put"
		const val OWNER_OP_VAULT_DELETE: String = "vault_delete"
		const val OWNER_OP_BLOB_BEGIN: String = "blob_begin"
		const val OWNER_OP_BLOB_CHUNK: String = "blob_chunk"
		const val OWNER_OP_BLOB_UPLOAD_STATUS: String = "blob_upload_status"
		const val OWNER_OP_ASSISTANT_HOME_READ: String = "assistant_home_read"
		const val OWNER_OP_ASSISTANT_HOME_PUT: String = "assistant_home_put"
		const val OWNER_OP_HOLD_CLAIM: String = "hold_claim"
		const val OWNER_OP_PHONE_HOLD_READ: String = "phone_hold_read"
		const val OWNER_OP_GATEWAY_BOOTSTRAP_PUT: String = "gateway_bootstrap_put"
		const val OWNER_OP_GATEWAY_BOOTSTRAP_STATUS: String = "gateway_bootstrap_status"
		const val SIGNING_TAG_ADMISSION: String = "ADMISSION_V1"
		const val SIGNING_TAG_REVOCATION: String = "REVOCATION_V1"
		const val SIGNING_TAG_SELF_REVOCATION: String = "SELF_REVOCATION_V1"
		const val SIGNING_TAG_REGISTER: String = "REGISTER_V1"
		const val SIGNING_TAG_DEVICE_JOIN: String = "DEVICE_JOIN_V1"
		const val SIGNING_TAG_OWNER_OP: String = "OWNEROP_V1"
		const val SIGNING_TAG_INBOX_ROW: String = "INBOXROW_V1"
		const val SIGNING_TAG_KEY_ENVELOPE: String = "KEYENVELOPE_V1"
		const val SIGNING_TAG_KEY_REQUEST: String = "KEYREQUEST_V1"
		const val SIGNING_TAG_KEY_RECEIPT: String = "KEYRECEIPT_V1"
		const val SIGNING_TAG_ROSTER: String = "ROSTER_V1"
		const val SIGNING_TAG_TRUST_PENDING: String = "TRUST_PENDING_V1"
		const val SIGNING_TAG_TRANSPORT_REQUEST: String = "TRANSPORT_REQUEST_V1"
		const val SIGNING_TAG_PROVISION_TENANT: String = "PROVISION_TENANT_V1"
		const val SIGNING_TAG_REMOVE_TENANT: String = "REMOVE_TENANT_V1"
		const val SIGNING_TAG_FIRST_ROOT: String = "FIRST_ROOT_V1"
		const val SIGNING_TAG_SET_DISPLAY_NAME: String = "SET_DISPLAY_NAME_V1"
		const val SIGNING_TAG_DELETE_DOMAIN: String = "DELETE_DOMAIN_V1"
		const val SIGNING_TAG_XDOMAIN_RELAY_GATE: String = "XDOMAIN_RELAY_GATE_V1"
		const val SIGNING_TAG_XDOMAIN_REVOKE: String = "XDOMAIN_REVOKE_V1"
		const val SIGNING_TAG_XDOMAIN_LINK: String = "XDOMAIN_LINK_V1"
		const val SIGNING_TAG_XDOMAIN_UNTRUST: String = "XDOMAIN_UNTRUST_V1"
		const val SIGNING_TAG_SAS_COMMIT: String = "SAS_COMMIT_V1"
		const val SIGNING_TAG_SAS: String = "SAS_V1"
		const val SIGNING_TAG_ENROLL_COMMIT: String = "ENROLL_COMMIT_V1"
		const val SIGNING_TAG_ENROLL_SAS: String = "ENROLL_SAS_V1"
		const val SIGNING_TAG_CODEX_AGENT: String = "CODEX_AGENT_V1"
		const val SIGNING_TAG_COPILOT_AGENT: String = "COPILOT_AGENT_V1"
		const val SIGNING_TAG_GATEWAY_BOOTSTRAP_PICKUP: String = "GATEWAY_BOOTSTRAP_PICKUP_V1"
		const val SIGNING_TAG_GATEWAY_BOOTSTRAP_ASK: String = "GATEWAY_BOOTSTRAP_ASK_V1"
		const val OP_OUTCOME_ACCEPTED: String = "accepted"
		const val OP_OUTCOME_REFUSED: String = "refused"
		const val OP_REASON_NOT_ADMITTED: String = "not admitted"
		const val OP_REASON_CLOCK_SKEW: String = "clock_skew"
		const val OP_REASON_NOT_SERVED: String = "not_served"
		const val SCHEDULE_REFUSED_TOO_MANY_FILES: String = "too_many_files"
		const val BOARD_OUTCOME_APPLIED: String = "applied"
		const val CONSOLE_REASON_CURSOR_STALE: String = "cursor_stale"
		const val GATEWAY_ERROR_STALE_INCARNATION: String = "stale_incarnation"
		const val GATEWAY_ERROR_NOT_REGISTERED: String = "not_registered"
		const val GATEWAY_ERROR_NOT_ADMITTED: String = "gateway_not_admitted"
		const val GATEWAY_ERROR_INBOX_UNAVAILABLE: String = "inbox_unavailable"
		const val GATEWAY_REASON_NO_WAITER: String = "no_waiter"
		const val CONTENT_NONCE_BYTES: Int = 12
		const val WIRE_NONCE_BYTES: Int = 18
		const val ROUTINE_FORGET_DAYS_DEFAULT: Int = 7
		const val ROUTINE_FORGET_DAYS_MIN: Int = 1
		const val ROUTINE_FORGET_DAYS_MAX: Int = 365
		const val MAX_POLICY_NAME_LEN: Int = 128
		const val ASSISTANT_RULE_CONDITIONS_MAX: Int = 256
		const val ASSISTANT_RULE_VALUE_MAX: Int = 200
		const val CONDITION_VALUES_MAX: Int = 256
		const val ASSISTANT_ROLE: String = "assistant"
		const val PHONE_HOLD_PLANE: String = "phoneHold"
		const val PHONE_HOLD_WINDOW_MS: Int = 600000
		const val PHONE_CAPABILITY_WAIT_MS: Int = 120000
		const val CONSOLE_VARIABLES_MAX: Int = 16
		const val CONSOLE_VALUE_BYTES: Int = 64000
		const val CONSOLE_VARIABLES_BYTES: Int = 256000
		const val CONSOLE_INSTANT_FLOOR: Long = 1000000000000L
		const val CONSOLE_INSTANT_CEILING: Long = 8640000000000000L
		const val CONSOLE_STRING_NEST_MAX: Int = 8
		const val AUTOMATION_ACTIONS_MAX: Int = 256
		const val AUTOMATION_INTERVAL_MAX_MIN: Int = 10080
		const val AUTOMATION_COOL_DOWN_MAX_SEC: Int = 86400
		const val AUTOMATION_HOLD_MAX_SEC: Int = 86400
		const val TRIGGER_SOURCE_MAX: Int = 1000
		const val MCP_NAME_MAX: Int = 64
		const val MCP_URL_MAX: Int = 500
		const val MCP_INTERVAL_MAX_MIN: Int = 1440
		const val MCP_ARGS_MAX_BYTES: Int = 8192
		const val MCP_HEADER_PATTERN: String = "^[A-Za-z0-9-]{1,64}\$"
		const val MCP_SCHEME_PATTERN: String = "^[A-Za-z0-9-]{0,32}\$"
		const val AUTOMATION_LABEL_MAX: Int = 80
		const val RETRY_FOR_MIN_DEFAULT: Int = 10
		const val RETRY_FOR_MIN_MIN: Int = 1
		const val RETRY_FOR_MIN_MAX: Int = 60
		const val FUNCTIONS_MAX: Int = 256
		const val FUNCTION_STEPS_MAX: Int = 256
		const val FUNCTION_STEPS_TOTAL_MAX: Int = 256
		const val FUNCTION_PARAMS_MAX: Int = 256
		const val FUNCTION_PARAM_NAME_PATTERN: String = "^[a-z][a-z0-9_]{0,31}\$"
		const val FUNCTION_PARAM_NAME_MAX: Int = 32
		const val STEP_ARGS_MAX: Int = 256
		const val STEP_TEXT_MAX: Int = 1000
		const val SWITCH_CASES_MAX: Int = 256
		const val SWITCH_CASE_VALUES_MAX: Int = 256
		const val SCRIPT_SOURCE_MAX: Int = 24000
		const val WAIT_MINUTES_MAX: Int = 1440
		const val RUN_VARIABLES_MAX: Int = 17
		const val WALK_ENTRIES_MAX: Int = 256
		const val RUN_FRAMES_MAX: Int = 256
		const val FUNCTION_NAME_MAX: Int = 80
		const val ASSISTANT_HOME_SEALED_MAX_BYTES: Int = 65536

		val CONSOLE_INSTANT_KEYS: Set<String> = setOf("at", "heardAt", "lastAt", "firedAt", "readAt", "lastSuccessAt", "nextPollAt")

		val SCRIPT_RESERVED: Set<String> = setOf("if", "else", "switch", "case", "default", "try", "catch", "while", "do", "for", "break", "continue", "return", "throw", "wait", "parallel", "start", "await", "all", "any")

		enum class ConsoleCompletes(val wire: String) {
			DEVICES("devices"),
			SENSORS("sensors"),
			READINGS("readings"),
			FIELDS("fields"),
			AUTOMATIONS("automations"),
			SOURCES("sources"),
			DEFINITIONS("definitions"),
			WATCHES("watches"),
			CONNECTIONS("connections"),
			TOOLS("tools"),
		}

		enum class ActionParamKind(val wire: String) {
			TEXT("text"),
			WORD("word"),
			DEVICE("device"),
			CHOICE("choice"),
			FUNCTION("function"),
			ARGS("args"),
			CONNECTION("connection"),
			TOOL("tool"),
			RECORD("record"),
		}

		enum class CrossingDirection(val wire: String) {
			ABOVE("above"),
			BELOW("below"),
		}

		enum class GivenType(val wire: String) {
			EVENT("event"),
			TEXT("text"),
			NUMBER("number"),
			DEVICE("device"),
			TIME("time"),
		}

		enum class FunctionParamType(val wire: String) {
			DEVICE("device"),
			TEXT("text"),
			NUMBER("number"),
		}

		enum class StepKind(val wire: String) {
			ACTION("action"),
			IF("if"),
			SWITCH("switch"),
			LOOP("loop"),
			VARIABLE("variable"),
			RUN_FUNCTION("run_function"),
			WAIT("wait"),
			TRY("try"),
			THROW("throw"),
			PARALLEL("parallel"),
			START("start"),
			AWAIT("await"),
			BREAK("break"),
			CONTINUE("continue"),
			RETURN("return"),
			COMMENT("comment"),
			UNPARSED("unparsed"),
		}

		enum class AutomationSaveRefusalCode(val wire: String) {
			CHANGED("changed"),
			GONE("gone"),
			FULL("full"),
			INVALID("invalid"),
			UNKNOWN_FUNCTION("unknown_function"),
			MIXED("mixed"),
			NEWER_APP("newer_app"),
			NOT_HOME("not_home"),
			CONFIRM("confirm"),
			NEWER_FUNCTION("newer_function"),
			NO_KEY("no_key"),
			UNWRITTEN("unwritten"),
			NEWER_AUTOMATION("newer_automation"),
			NO_FREE_ID("no_free_id"),
			LOOP("loop"),
			UNNAMED("unnamed"),
		}

		enum class AutomationSaveRecord(val wire: String) {
			AUTOMATION("automation"),
			FUNCTION("function"),
		}

		enum class AutomationIssueLevel(val wire: String) {
			INACTIVE("inactive"),
			ERROR("error"),
			WARNING("warning"),
		}

		enum class IssueCause(val wire: String, val level: AutomationIssueLevel) {
			EMPTY_CASE("empty_case", AutomationIssueLevel.ERROR),
			REPEATED_VALUE("repeated_value", AutomationIssueLevel.ERROR),
			VANISHED("vanished", AutomationIssueLevel.WARNING),
			UNKNOWN_FIELD("unknown_field", AutomationIssueLevel.INACTIVE),
			UNTAKEN_OPERATOR("untaken_operator", AutomationIssueLevel.INACTIVE),
			TOO_LONG("too_long", AutomationIssueLevel.ERROR),
			TOO_MANY("too_many", AutomationIssueLevel.ERROR),
			TRIGGER("trigger", AutomationIssueLevel.INACTIVE),
			UNREADY("unready", AutomationIssueLevel.INACTIVE),
			SHADOWS("shadows", AutomationIssueLevel.WARNING),
			UNFIT("unfit", AutomationIssueLevel.ERROR),
			LEFT("left", AutomationIssueLevel.INACTIVE),
			UNREAD("unread", AutomationIssueLevel.INACTIVE),
			UNPARSED("unparsed", AutomationIssueLevel.ERROR),
		}

		enum class AutomationRunRefusal(val wire: String) {
			GONE("gone"),
			OFF("off"),
			INVALID("invalid"),
			AWAY("away"),
			NOT_ADMITTED("not_admitted"),
		}

		enum class McpFailureCode(val wire: String) {
			NO_KEY("no_key"),
			NOT_READY("not_ready"),
			UNAUTHORIZED("unauthorized"),
			NOT_FOUND("not_found"),
			STATUS("status"),
			UNREACHABLE("unreachable"),
			TIMEOUT("timeout"),
			TOO_LARGE("too_large"),
			BAD_ANSWER("bad_answer"),
			TOOL_ERROR("tool_error"),
			NOT_READ_ONLY("not_read_only"),
		}

		enum class McpRefusal(val wire: String) {
			BAD_URL("bad_url"),
			NAME_TAKEN("name_taken"),
			FULL("full"),
			CHANGED("changed"),
			GONE("gone"),
			INVALID("invalid"),
			NEWER_BUILD("newer_build"),
			UNSAVED("unsaved"),
		}

		enum class RunOutcome(val wire: String) {
			DONE("done"),
			FAILED("failed"),
			UNSURE("unsure"),
			SKIPPED("skipped"),
		}

		enum class PolicyRefusalCode(val wire: String) {
			SAME_COMMAND("same_command"),
			TAKEN("taken"),
			NO_COMMAND("no_command"),
			NONE("none"),
			FULL("full"),
			TOO_MANY_COMMANDS("too_many_commands"),
			COMMAND_TOO_LONG("command_too_long"),
			INVALID("invalid"),
			MOVED("moved"),
			GONE("gone"),
			DELETED("deleted"),
			SPENT("spent"),
			UNWRITTEN("unwritten"),
		}

		enum class VaultTypedWhyCode(val wire: String) {
			NO_POLICY("no_policy"),
			POLICY_OFF("policy_off"),
			BINDING_UNUSABLE("binding_unusable"),
		}

		enum class VaultUnusableCode(val wire: String) {
			MISSING("missing"),
			EMPTY("empty"),
			NOT_ALLOWED("not_allowed"),
		}

		enum class VaultAnswerRefusalCode(val wire: String) {
			EXPIRED("expired"),
			ANSWERED("answered"),
			NOT_TYPED("not_typed"),
			UNREADY("unready"),
			UNUSABLE("unusable"),
			BOUND_ELSEWHERE("bound_elsewhere"),
			TARGET_OFF("target_off"),
			CANNOT_REMEMBER("cannot_remember"),
		}

		object ConsoleOpKind {
			const val SEND: String = "send"
			const val RESPOND: String = "respond"
			const val PEEK: String = "peek"
			const val TMUX_SEND: String = "tmux_send"
			const val CREATE_SESSION: String = "create_session"
			const val RELOAD_PLUGINS: String = "reload_plugins"
			const val SESSION_PROMPT: String = "session_prompt"
			const val SESSION_PROMPT_ANSWER: String = "session_prompt_answer"
			const val FORGET: String = "forget"
			const val CLOSE_SESSION: String = "close_session"
			const val RENAME_SESSION: String = "rename_session"
			const val WAKE: String = "wake"
			const val SESSION_CUT_PLAN: String = "session_cut_plan"
			const val SESSION_CUT_START: String = "session_cut_start"
			const val CONTAINER_START: String = "container_start"
			const val CONTAINER_STOP: String = "container_stop"
			const val LIST_DIRS: String = "list_dirs"
			const val WORKSPACE_TREE: String = "workspace_tree"
			const val WORKSPACE_FILE: String = "workspace_file"
			const val WORKSPACE_OUTLINE: String = "workspace_outline"
			const val WORKSPACE_SYMBOL_SOURCE: String = "workspace_symbol_source"
			const val WORKSPACE_SYMBOL_KNOWLEDGE: String = "workspace_symbol_knowledge"
			const val WORKSPACE_SAVE_SPAN: String = "workspace_save_span"
			const val WORKSPACE_FILE_STATE: String = "workspace_file_state"
			const val WORKSPACE_MUTATE_FILE: String = "workspace_mutate_file"
			const val WORKSPACE_SYMBOL_FACET: String = "workspace_symbol_facet"
			const val WORKSPACE_FILE_HISTORY: String = "workspace_file_history"
			const val WORKSPACE_PAINT_TEXT: String = "workspace_paint_text"
			const val CROSS_DOMAIN_LISTEN: String = "cross_domain_listen"
			const val CROSS_DOMAIN_REQUEST: String = "cross_domain_request"
			const val CROSS_DOMAIN_CONFIRM: String = "cross_domain_confirm"
			const val CROSS_DOMAIN_LISTEN_STATE: String = "cross_domain_listen_state"
			const val CROSS_DOMAIN_CANCEL: String = "cross_domain_cancel"
			const val CROSS_DOMAIN_LIST_PEERS: String = "cross_domain_list_peers"
			const val CROSS_DOMAIN_UNLINK: String = "cross_domain_unlink"
			const val CROSS_DOMAIN_UNTRUST: String = "cross_domain_untrust"
			const val VAULT_ANSWER: String = "vault_answer"
			const val VAULT_ANSWER_ENTRY: String = "vault_answer_entry"
			const val VAULT_GRANTS: String = "vault_grants"
			const val VAULT_REVOKE: String = "vault_revoke"
			const val RUNBOOK_LIST: String = "runbook_list"
			const val RUNBOOK_PUT: String = "runbook_put"
			const val RUNBOOK_DELETE: String = "runbook_delete"
			const val RUNBOOK_PREVIEW: String = "runbook_preview"
			const val RUNBOOK_FIRE: String = "runbook_fire"
			const val ROUTINE_LIST: String = "routine_list"
			const val ROUTINE_PUT: String = "routine_put"
			const val ROUTINE_NEXT: String = "routine_next"
			const val ROUTINE_DELETE: String = "routine_delete"
			const val ROUTINE_ENABLE: String = "routine_enable"
			const val ROUTINE_RUN_NOW: String = "routine_run_now"
			const val ROUTINE_RUN: String = "routine_run"
			const val ROUTINE_DISMISS: String = "routine_dismiss"
			const val POLICY_LIST: String = "policy_list"
			const val POLICY_PUT: String = "policy_put"
			const val POLICY_DELETE: String = "policy_delete"
			const val POLICY_ENABLE: String = "policy_enable"
			const val DEVICE_LIST: String = "device_list"
			const val DEVICE_READ: String = "device_read"
			const val DEVICE_READING_POST: String = "device_reading_post"
			const val DEVICE_SCAN: String = "device_scan"
			const val DEVICE_HOME_NETWORK: String = "device_home_network"
			const val DEVICE_ADD: String = "device_add"
			const val DEVICE_RENAME: String = "device_rename"
			const val DEVICE_REMOVE: String = "device_remove"
			const val DEVICE_SET: String = "device_set"
			const val DEVICE_SCHEDULE_PUT: String = "device_schedule_put"
			const val DEVICE_SETTING_PUT: String = "device_setting_put"
			const val MCP_LIST: String = "mcp_list"
			const val MCP_CONNECTION_PUT: String = "mcp_connection_put"
			const val MCP_CONNECTION_REMOVE: String = "mcp_connection_remove"
			const val MCP_TOOLS: String = "mcp_tools"
			const val MCP_WATCH_PUT: String = "mcp_watch_put"
			const val MCP_WATCH_REMOVE: String = "mcp_watch_remove"
			const val MCP_WATCH_READ: String = "mcp_watch_read"
			const val RADIO_SETTINGS: String = "radio_settings"
			const val RADIO_SETTINGS_PUT: String = "radio_settings_put"
			const val CONSOLE_DESCRIBE: String = "console_describe"
			const val CONSOLE_IDS: String = "console_ids"
			const val CONSOLE_EVAL: String = "console_eval"
			const val ASSISTANT_STATE: String = "assistant_state"
			const val ASSISTANT_SOURCE_GRANTS: String = "assistant_source_grants"
			const val ASSISTANT_SOURCE_ENABLED: String = "assistant_source_enabled"
			const val ASSISTANT_SOURCE_CHECK: String = "assistant_source_check"
			const val AUTOMATION_LIST: String = "automation_list"
			const val AUTOMATION_PUT: String = "automation_put"
			const val AUTOMATION_SAVE: String = "automation_save"
			const val AUTOMATION_CHECK: String = "automation_check"
			const val AUTOMATION_DELETE: String = "automation_delete"
			const val AUTOMATION_PREVIEW: String = "automation_preview"
			const val AUTOMATION_RUN: String = "automation_run"
			const val SCRIPT_PRINT: String = "script_print"
			const val SCRIPT_PARSE: String = "script_parse"
			const val ASSISTANT_SAFETY: String = "assistant_safety"
			const val ASSISTANT_TEMPERATURE_UNIT: String = "assistant_temperature_unit"
			const val ASSISTANT_SEND_ANSWER: String = "assistant_send_answer"
			const val PHONE_CAPABILITY_ANSWER: String = "phone_capability_answer"
			const val ASSISTANT_ACT_ANSWER: String = "assistant_act_answer"
		}

		object SocketFrame {
			const val WELCOME: String = "welcome"
			const val INBOX_ROWS: String = "inbox_rows"
			const val PLANE: String = "plane"
			const val REFUSED: String = "refused"
			const val PONG: String = "pong"
		}

		object KeyOpKind {
			const val KEY_REQUEST: String = "key_request"
			const val KEY_GRANT: String = "key_grant"
			const val KEY_RECEIPT: String = "key_receipt"
			const val KEY_RECEIPTS_READ: String = "key_receipts_read"
		}

		object RecordOutcome {
			const val DONE: String = "done"
			const val NOT_FOUND: String = "not_found"
			const val RATE_LIMITED: String = "rate_limited"
			const val UNCERTAIN: String = "uncertain"
			const val NOT_ATTEMPTED: String = "not_attempted"
			const val RAN: String = "ran"
			const val UNAVAILABLE: String = "unavailable"
			const val REFUSED: String = "refused"
		}

		object PhoneCapabilityKey {
			const val STATUS: String = "status"
			const val CONTACTS_SEARCH: String = "contacts_search"
			const val CALENDAR_EVENTS: String = "calendar_events"
			const val NOTIFICATIONS_RECENT: String = "notifications_recent"
			const val NOTIFICATION_REPLY: String = "notification_reply"
			const val TORCH: String = "torch"
			const val MAPS_OPEN: String = "maps_open"
			const val APP_OPEN: String = "app_open"
			const val ALARM_SET: String = "alarm_set"
			const val TIMER_SET: String = "timer_set"
			const val SMS: String = "sms"
			const val CALL: String = "call"
			const val IFTTT_TRIGGER: String = "ifttt_trigger"
		}

		object PhoneUnavailableReason {
			const val NOT_GRANTED: String = "not_granted"
			const val DISABLED: String = "disabled"
			const val NOT_SHOWING: String = "not_showing"
			const val APP_MISSING: String = "app_missing"
			const val NOT_SUPPORTED: String = "not_supported"
			const val NO_HOLDER: String = "no_holder"
			const val NOT_READY: String = "not_ready"
			const val TIMEOUT: String = "timeout"
			const val UNREACHABLE: String = "unreachable"
		}

		object ScheduledFailureReason {
			const val MALFORMED_BODY: String = "malformed_body"
			const val BAD_TAG: String = "bad_tag"
			const val DELIVERY_UNAVAILABLE: String = "delivery_unavailable"
			const val TARGET_MISMATCH: String = "target_mismatch"
			const val DELIVERY_REFUSED: String = "delivery_refused"
			const val DELIVERY_FAILED: String = "delivery_failed"
		}

		object DeviceKind {
			const val SWITCH: String = "switch"
			const val SENSOR: String = "sensor"
			const val CAMERA: String = "camera"
		}

		object DeviceDriver {
			const val KASA: String = "kasa"
			const val GOVEE: String = "govee"
			const val TAPO: String = "tapo"
		}

		object DeviceRadio {
			const val GATEWAY: String = "gateway"
			const val PHONES: String = "phones"
		}

		object DeviceState {
			const val ON: String = "on"
			const val OFF: String = "off"
			const val UNKNOWN: String = "unknown"
			const val UNREACHABLE: String = "unreachable"
		}

		object DeviceScheduleAction {
			const val ON: String = "on"
			const val OFF: String = "off"
		}

		object DeviceVerb {
			const val ON: String = "on"
			const val OFF: String = "off"
			const val TOGGLE: String = "toggle"
		}

		object DeviceCloudState {
			const val BOUND: String = "bound"
			const val DISCONNECTED: String = "disconnected"
		}

		object DeviceRefusalCode {
			const val NOT_FOUND: String = "not_found"
			const val STALE: String = "stale"
			const val EXISTS: String = "exists"
			const val FULL: String = "full"
			const val INVALID: String = "invalid"
			const val WRONG_DEVICE: String = "wrong_device"
			const val NOT_SUPPORTED: String = "not_supported"
			const val TOGGLE_UNKNOWN: String = "toggle_unknown"
			const val UNREACHABLE: String = "unreachable"
			const val TIMEOUT: String = "timeout"
			const val DEVICE_ERROR: String = "device_error"
			const val WRITE_FAILED: String = "write_failed"
			const val DAEMON_AWAY: String = "daemon_away"
			const val SCAN_FAILED: String = "scan_failed"
			const val NO_RADIO: String = "no_radio"
		}

		object DeviceEffect {
			const val NONE: String = "none"
			const val UNKNOWN: String = "unknown"
		}

		object KasaSettingKey {
			const val LED: String = "led"
			const val CLOUD: String = "cloud"
		}
	}

	/** Address and store separator. */
	const val ADDRESS_SEP: String = "."

	/** Channel key tag. */
	const val CONV_TAG: String = "conv"

	/** Broadcast key tag. */
	const val NOTICE_TAG: String = "notice"

	/** Default session. */
	const val DEFAULT_SESSION: String = "claude"

	/** Address slug pattern. */
	const val SLUG_PATTERN: String = "^[a-z0-9][a-z0-9_-]*\$"

	const val MAX_SLUG_LEN: Int = 64

	const val MAX_CONV_ID_LEN: Int = 128

	/** Blob chunk size. */
	const val BLOB_CHUNK_BYTES: Int = 1048576

	/** Blob size limit. Enforced where the bytes land: a stated size is the sender's claim. */
	const val MAX_BLOB_BYTES: Long = 500000000

	/** Unprompted fetch threshold, not an attachment cap. The wire still carries MAX_BLOB_BYTES. */
	const val BOARD_AUTO_DOWNLOAD_MAX_BYTES: Long = 25000000

	/** Board attachment limit. */
	const val BOARD_ATTACHMENTS_MAX: Int = 10

	/** File cap per message. */
	const val CHANNEL_FILES_MAX: Int = 10
}

@Serializable
data class RowRecipient(
	@EncodeDefault
	val kind: String = "holder",
)

@Serializable
data class RowStamp(
	val holder: String,
)

@Serializable
data class PhoneHold(
	val holder: String,
	val label: String,
	val claimedAt: Long,
	val version: Long,
)

@Serializable
data class PhoneHoldPlane(
	val version: Long,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val hold: PhoneHold? = null,
)

@Serializable
data class HoldClaimValue(
	@EncodeDefault
	val kind: String = "hold_claim",
)

@Serializable
data class HoldClaimResult(
	val hold: PhoneHold,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val lineage: PlaneLineage? = null,
)

@Serializable
data class PhoneHoldReadValue(
	@EncodeDefault
	val kind: String = "phone_hold_read",
)

@Serializable
data class PhoneStatusKey(
	val key: String,
	val available: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	val needs: List<String>,
)

@Serializable
data class PhoneContact(
	val id: String,
	val name: String,
	val phones: List<String>,
	val emails: List<String>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val birthday: String? = null,
)

@Serializable
class PhoneStatusRequest

@Serializable
data class PhoneStatusAnswer(
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val holder: String? = null,
	val keys: List<PhoneStatusKey>,
)

@Serializable
data class ContactsSearchRequest(
	/** A name, number or email fragment. */
	val query: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val limit: Long? = null,
)

@Serializable
data class ContactsSearchAnswer(
	val contacts: List<PhoneContact>,
)

@Serializable
data class CalendarEventsRequest(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val from: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val days: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val query: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val limit: Long? = null,
)

@Serializable
data class CalendarEventsAnswer(
	val events: List<PhoneCalendarEvent>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val partial: Boolean? = null,
)

@Serializable
data class NotificationsRecentRequest(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val app: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val limit: Long? = null,
)

@Serializable
data class NotificationsRecentAnswer(
	val notifications: List<PhoneNotification>,
)

@Serializable
data class NotificationReplyRequest(
	val id: String,
	val text: String,
)

@Serializable
data class NotificationReplyAnswer(
	val sent: Boolean,
)

@Serializable
data class TorchRequest(
	val on: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val strength: Long? = null,
)

@Serializable
data class TorchAnswer(
	val on: Boolean,
	val levels: Long,
)

@Serializable
data class MapsOpenRequest(
	val query: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val navigate: Boolean? = null,
)

@Serializable
data class MapsOpenAnswer(
	val opened: Boolean,
)

@Serializable
data class AppOpenRequest(
	val app: String,
)

@Serializable
data class AppOpenAnswer(
	val opened: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val `package`: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val candidates: List<LaunchableApp>? = null,
)

@Serializable
data class AlarmSetRequest(
	val hour: Long,
	val minutes: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val message: String? = null,
)

@Serializable
data class AlarmSetAnswer(
	val set: Boolean,
)

@Serializable
data class TimerSetRequest(
	val seconds: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val message: String? = null,
)

@Serializable
data class TimerSetAnswer(
	val set: Boolean,
)

@Serializable
data class SmsRequest(
	val to: String,
	val body: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val send: Boolean? = null,
)

@Serializable
data class SmsAnswer(
	val sent: Boolean,
	val parts: Long,
)

@Serializable
data class CallRequest(
	val number: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val place: Boolean? = null,
)

@Serializable
data class CallAnswer(
	val calling: Boolean,
)

@Serializable
data class IftttTriggerRequest(
	val event: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val value1: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val value2: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val value3: String? = null,
)

@Serializable
data class IftttTriggerAnswer(
	val status: Long,
	val ok: Boolean,
)

@Serializable
data class PhoneCapabilityRow(
	val requestId: String,
	val key: String,
	val params: JsonElement,
	val guard: String,
	val deadlineAt: Long,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class PhoneCapabilityAnswer {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val answer: JsonElement,
	) : PhoneCapabilityAnswer()

	@Serializable
	@SerialName("unavailable")
	data class Unavailable(
		val reason: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val needs: List<String>? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val detail: String? = null,
	) : PhoneCapabilityAnswer()
}

@Serializable
data class AssistantActRequest(
	val requestId: String,
	val key: String,
	val label: String,
	val summary: String,
	val deadlineAt: Long,
)

@Serializable
data class ChannelFile(
	val filename: String,
	val mime: String,
	val size: Long,
	val descriptiveKey: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val modifiedAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val blobId: String? = null,
	val role: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val ref: RefFileMeta? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val cardTitle: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val cardGroup: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val cardWidth: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val cardHeight: Long? = null,
)

@Serializable
data class TeamInfo(
	val team: String,
	val gatewayId: String,
	val domainId: String,
	val status: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val mode: String? = null,
	val kind: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sessionLabel: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val harness: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val role: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val description: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val version: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lastActive: Long? = null,
	val queue_depth: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val working: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val needsLogin: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val limitBlocked: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val limitDetail: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val workflow: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val teammates: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val compacting: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val promptId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val presenceFresh: String? = null,
)

@Serializable
data class MailboxEntry(
	val seq: Long,
	val at: Long,
	val kind: String,
	val session_id: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val from: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val to: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val dedupeKey: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val opId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val title: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val summary: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val body: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val fullSpoken: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val status: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val files: List<ChannelFile>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val pluginId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val actionType: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val payload: JsonObject? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val notify: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val threads: List<AssistantRecordThread>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val guard: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val launch: String? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class CrossDomainShareTarget {
	@Serializable
	@SerialName("domain")
	data class Domain(
		val domainId: String,
	) : CrossDomainShareTarget()

	@Serializable
	@SerialName("everyone_trusted")
	data object EveryoneTrusted : CrossDomainShareTarget()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleOp {
	@Serializable
	@SerialName("send")
	data class Send(
		val to: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val domainId: String? = null,
		val body: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val files: List<ChannelFile>? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("respond")
	data class Respond(
		val session_id: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val status: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val response: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val replyAsJson: JsonObject? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val files: List<ChannelFile>? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("peek")
	data class Peek(
		val target: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val sinceHash: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("tmux_send")
	data class TmuxSend(
		val target: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val text: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val key: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val submit: Boolean? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("create_session")
	data class CreateSession(
		val target: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val sessionName: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val displayLabel: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val workdir: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val harness: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("reload_plugins")
	data class ReloadPlugins(
		val target: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("session_prompt")
	data class SessionPrompt(
		val target: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("session_prompt_answer")
	data class SessionPromptAnswer(
		val target: String,
		val promptId: String,
		val decision: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val reason: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("forget")
	data class Forget(
		val target: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val boardDisposition: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("close_session")
	data class CloseSession(
		val target: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("rename_session")
	data class RenameSession(
		val target: String,
		val sessionLabel: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("wake")
	data class Wake(
		val target: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val harness: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("session_cut_plan")
	data class SessionCutPlan(
		val target: String,
		val mode: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val rowAt: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val rowText: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("session_cut_start")
	data class SessionCutStart(
		val target: String,
		val mode: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val rowAt: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val rowText: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("container_start")
	data class ContainerStart(
		val target: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("container_stop")
	data class ContainerStop(
		val target: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("list_dirs")
	data class ListDirs(
		val path: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val spawn: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_tree")
	data class WorkspaceTree(
		val target: String,
		val path: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_file")
	data class WorkspaceFile(
		val target: String,
		val path: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_outline")
	data class WorkspaceOutline(
		val target: String,
		val path: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_symbol_source")
	data class WorkspaceSymbolSource(
		val target: String,
		val symbolId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_symbol_knowledge")
	data class WorkspaceSymbolKnowledge(
		val target: String,
		val symbolId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_save_span")
	data class WorkspaceSaveSpan(
		val target: String,
		val symbolId: String,
		val expectedSpanHash: String,
		val text: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_file_state")
	data class WorkspaceFileState(
		val target: String,
		val path: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_mutate_file")
	data class WorkspaceMutateFile(
		val target: String,
		val mutation: WorkspaceFileMutation,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_symbol_facet")
	data class WorkspaceSymbolFacet(
		val target: String,
		val symbolId: String,
		val facet: WorkspaceFacet,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_file_history")
	data class WorkspaceFileHistory(
		val target: String,
		val path: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("workspace_paint_text")
	data class WorkspacePaintText(
		val target: String,
		val path: String,
		val text: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("cross_domain_listen")
	data object CrossDomainListen : ConsoleOp()

	@Serializable
	@SerialName("cross_domain_request")
	data class CrossDomainRequest(
		val listeningToken: String,
		val pin: String,
		val requesterOwnerSignPub: String,
		val requesterDomainId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("cross_domain_confirm")
	data class CrossDomainConfirm(
		val pin: String,
		val mySignedLink: SignedXDomainLink,
	) : ConsoleOp()

	@Serializable
	@SerialName("cross_domain_listen_state")
	data class CrossDomainListenState(
		val listeningToken: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("cross_domain_cancel")
	data class CrossDomainCancel(
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val listeningToken: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val pin: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("cross_domain_list_peers")
	data object CrossDomainListPeers : ConsoleOp()

	@Serializable
	@SerialName("cross_domain_unlink")
	data class CrossDomainUnlink(
		val domainId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("cross_domain_untrust")
	data class CrossDomainUntrust(
		val ownerSignPub: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("vault_answer")
	data class VaultAnswer(
		val requestId: String,
		val decision: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val value: ContentEnvelope? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val note: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("vault_answer_entry")
	data class VaultAnswerEntry(
		val requestId: String,
		val entryId: String,
		val decision: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val remember: VaultRemember? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("vault_grants")
	data object VaultGrants : ConsoleOp()

	@Serializable
	@SerialName("vault_revoke")
	data class VaultRevoke(
		val grantId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("runbook_list")
	data object RunbookList : ConsoleOp()

	@Serializable
	@SerialName("runbook_put")
	data class RunbookPut(
		val runbook: Runbook,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val baseRevision: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val overwrite: Boolean? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("runbook_delete")
	data class RunbookDelete(
		val runbookId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("runbook_preview")
	data class RunbookPreview(
		val runbookId: String,
		val values: JsonObject,
	) : ConsoleOp()

	@Serializable
	@SerialName("runbook_fire")
	data class RunbookFire(
		val runbookId: String,
		val values: JsonObject,
		val into: RunbookFireTarget,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val expectedRevision: Long? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("routine_list")
	data object RoutineList : ConsoleOp()

	@Serializable
	@SerialName("routine_put")
	data class RoutinePut(
		val routine: Routine,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val baseRevision: Long? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("routine_next")
	data class RoutineNext(
		val routine: Routine,
	) : ConsoleOp()

	@Serializable
	@SerialName("routine_delete")
	data class RoutineDelete(
		val routineId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("routine_enable")
	data class RoutineEnable(
		val routineId: String,
		val enabled: Boolean,
		val baseRevision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("routine_run_now")
	data class RoutineRunNow(
		val routineId: String,
		val occurrenceId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("routine_run")
	data class RoutineRun(
		val routineId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("routine_dismiss")
	data class RoutineDismiss(
		val routineId: String,
		val occurrenceId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("policy_list")
	data object PolicyList : ConsoleOp()

	@Serializable
	@SerialName("policy_put")
	data class PolicyPut(
		val policy: AuthorizationPolicy,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val baseRevision: Long? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("policy_delete")
	data class PolicyDelete(
		val policyId: String,
		val baseRevision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("policy_enable")
	data class PolicyEnable(
		val policyId: String,
		val enabled: Boolean,
		val baseRevision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("device_list")
	data object DeviceList : ConsoleOp()

	@Serializable
	@SerialName("device_read")
	data class DeviceRead(
		val id: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("device_reading_post")
	data class DeviceReadingPost(
		val id: String,
		val advert: DeviceAdvert,
		val at: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("device_scan")
	data object DeviceScan : ConsoleOp()

	@Serializable
	@SerialName("device_home_network")
	data object DeviceHomeNetwork : ConsoleOp()

	@Serializable
	@SerialName("device_add")
	data class DeviceAdd(
		val mac: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val address: String? = null,
		val name: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val radio: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val definition: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val advert: DeviceAdvert? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val driver: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val credential: DeviceCameraCredential? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("device_rename")
	data class DeviceRename(
		val id: String,
		val name: String,
		val revision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("device_remove")
	data class DeviceRemove(
		val id: String,
		val revision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("device_set")
	data class DeviceSet(
		val id: String,
		val verb: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("device_schedule_put")
	data class DeviceSchedulePut(
		val id: String,
		val revision: Long,
		val base: DeviceSchedule,
		val schedule: DeviceSchedule,
	) : ConsoleOp()

	@Serializable
	@SerialName("device_setting_put")
	data class DeviceSettingPut(
		val id: String,
		val revision: Long,
		val setting: com.atelier_nyaarium.switchboard.proto.DeviceSettingPut,
	) : ConsoleOp()

	@Serializable
	@SerialName("mcp_list")
	data object McpList : ConsoleOp()

	@Serializable
	@SerialName("mcp_connection_put")
	data class McpConnectionPut(
		val id: String,
		val connection: McpConnection,
		val baseRevision: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val entryId: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("mcp_connection_remove")
	data class McpConnectionRemove(
		val id: String,
		val baseRevision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("mcp_tools")
	data class McpTools(
		val id: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("mcp_watch_put")
	data class McpWatchPut(
		val id: String,
		val watch: McpWatch,
		val baseRevision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("mcp_watch_remove")
	data class McpWatchRemove(
		val id: String,
		val baseRevision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("mcp_watch_read")
	data class McpWatchRead(
		val id: String,
		val poll: Boolean,
	) : ConsoleOp()

	@Serializable
	@SerialName("radio_settings")
	data object RadioSettings : ConsoleOp()

	@Serializable
	@SerialName("radio_settings_put")
	data class RadioSettingsPut(
		val restart: Boolean,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val entryId: String? = null,
		val baseRevision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("console_describe")
	data class ConsoleDescribe(
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val script: Boolean? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("console_ids")
	data object ConsoleIds : ConsoleOp()

	@Serializable
	@SerialName("console_eval")
	data class ConsoleEval(
		val expr: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val limit: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val variables: JsonObject? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("assistant_state")
	data object AssistantState : ConsoleOp()

	@Serializable
	@SerialName("assistant_source_grants")
	data class AssistantSourceGrants(
		val sourceId: String,
		val entryIds: List<String>,
	) : ConsoleOp()

	@Serializable
	@SerialName("assistant_source_enabled")
	data class AssistantSourceEnabled(
		val sourceId: String,
		val enabled: Boolean,
	) : ConsoleOp()

	@Serializable
	@SerialName("assistant_source_check")
	data class AssistantSourceCheck(
		val sourceId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("automation_list")
	data object AutomationList : ConsoleOp()

	@Serializable
	@SerialName("automation_put")
	data class AutomationPut(
		val automationId: String,
		val automation: Automation,
		val baseRevision: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val confirmed: Boolean? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("automation_save")
	data class AutomationSave(
		val automationId: String,
		val automation: Automation,
		val automationBase: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val function: AutomationSaveFunction? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val runFunctions: List<AutomationSaveRunFunction>? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val functionBase: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val confirmed: Boolean? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("automation_check")
	data class AutomationCheck(
		val automationId: String,
		val automation: Automation,
		val automationBase: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val function: AutomationSaveFunction? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val runFunctions: List<AutomationSaveRunFunction>? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val functionBase: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val confirmed: Boolean? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("automation_delete")
	data class AutomationDelete(
		val automationId: String,
		val baseRevision: Long,
	) : ConsoleOp()

	@Serializable
	@SerialName("automation_preview")
	data class AutomationPreview(
		val trigger: AutomationTrigger,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val text: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val params: List<FunctionParam>? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val args: JsonObject? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val condition: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val variables: List<String>? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("automation_run")
	data class AutomationRun(
		val automationId: String,
		val callId: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("script_print")
	data class ScriptPrint(
		val steps: List<FunctionStep>,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val trigger: AutomationTrigger? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val params: List<FunctionParam>? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val functions: List<ScriptFunction>? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("script_parse")
	data class ScriptParse(
		val text: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val trigger: AutomationTrigger? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val params: List<FunctionParam>? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val functions: List<ScriptFunction>? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val place: ScriptPlaceRequest? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("assistant_safety")
	data class AssistantSafety(
		val approveEverySend: Boolean,
	) : ConsoleOp()

	@Serializable
	@SerialName("assistant_temperature_unit")
	data class AssistantTemperatureUnit(
		val temperatureUnit: String,
	) : ConsoleOp()

	@Serializable
	@SerialName("assistant_send_answer")
	data class AssistantSendAnswer(
		val requestId: String,
		val decision: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val note: String? = null,
	) : ConsoleOp()

	@Serializable
	@SerialName("phone_capability_answer")
	data class PhoneCapabilityAnswer(
		val requestId: String,
		val answer: com.atelier_nyaarium.switchboard.proto.PhoneCapabilityAnswer,
	) : ConsoleOp()

	@Serializable
	@SerialName("assistant_act_answer")
	data class AssistantActAnswer(
		val requestId: String,
		val decision: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val note: String? = null,
	) : ConsoleOp()
}

@Serializable
data class ConsolePollResult(
	val entries: List<MailboxEntry>,
	val cursor: Long,
	val dropped: Long,
	val epoch: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val domainVersion: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val domain: DomainSnapshot? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val presence: List<TeamInfo>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val presenceVersions: List<PresenceVersion>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val linkedPeers: List<CrossDomainPeerEntry>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val linkedPeersVersion: LinkedPeersVersion? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val readAnchors: List<ReadAnchorWireEntry>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val readAnchorsVersion: ReadAnchorsVersion? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val taskBoard: List<BoardEntry>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val taskBoardVersion: TaskBoardVersion? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val taskBoardTruncated: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val settled: String? = null,
)

@Serializable
data class FirstRoot(
	val domainId: String,
	val ownerSignPub: String,
	val ownerBoxPub: String,
	val nonce: String,
	val issuedAt: Long,
)

@Serializable
data class SignedFirstRoot(
	val firstRoot: FirstRoot,
	val signature: String,
)

@Serializable
data class CrossDomainPresenceEntry(
	val domainId: String,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val displayName: String? = null,
	val version: CrossDomainPresenceVersion,
	val sessions: List<CrossDomainPresenceSession>,
	val lastRefreshedAt: Long,
)

@Serializable
data class ConsoleSendResult(
	val session_id: String,
	val status: String,
)

@Serializable
data class ConsoleRespondResult(
	val delivered: Boolean,
)

@Serializable
data class ConsoleHelloFrame(
	@EncodeDefault
	val type: String = "hello",
	val ownerOp: OwnerOp,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val mode: String? = null,
)

@Serializable
data class ConsoleAckFrame(
	@EncodeDefault
	val type: String = "ack",
	val incarnation: Long,
	val cursor: Long,
	val cursorEpoch: Long,
)

@Serializable
data class ConsolePingFrame(
	@EncodeDefault
	val type: String = "ping",
	val incarnation: Long,
)

@Serializable
data class ConsoleWelcomeFrame(
	@EncodeDefault
	val type: String = "welcome",
	val incarnation: Long,
	val cursor: Long,
	val cursorEpoch: Long,
	val floor: Long,
	val versions: JsonObject,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val migrationEpoch: Long? = null,
)

@Serializable
data class ConsoleInboxRowsFrame(
	@EncodeDefault
	val type: String = "inbox_rows",
	val incarnation: Long,
	val rows: List<InboxRow>,
	val cursor: Long,
)

@Serializable
data class ConsolePlaneFrame(
	@EncodeDefault
	val type: String = "plane",
	val incarnation: Long,
	val name: String,
	val lineage: PlaneLineage,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val payload: JsonElement? = null,
)

@Serializable
data class ConsoleRefusedFrame(
	@EncodeDefault
	val type: String = "refused",
	val reason: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val floor: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val dropped: Long? = null,
)

@Serializable
data class ConsolePongFrame(
	@EncodeDefault
	val type: String = "pong",
	val incarnation: Long,
)

@Serializable
data class ConsolePeekResult(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val ansi: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val text: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val kind: String? = null,
	val hash: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val unchanged: Boolean? = null,
)

@Serializable
data class ConsoleTmuxSendResult(
	val sent: Boolean,
)

@Serializable
data class ConsoleCreateSessionResult(
	val created: Boolean,
	val id: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sessionLabel: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val labelSanitized: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val status: String? = null,
)

@Serializable
data class ConsoleReloadPluginsResult(
	val initiated: Boolean,
)

@Serializable
data class ConsoleContainerResult(
	val accepted: Boolean,
)

@Serializable
data class ConsoleSessionPromptResult(
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val prompt: SessionPrompt? = null,
)

@Serializable
data class ConsoleSessionPromptAnswerResult(
	val outcome: String,
)

@Serializable
data class ConsoleForgetResult(
	val killed: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val boardDisposition: String? = null,
)

@Serializable
data class ConsoleReportReadResult(
	val advanced: Boolean,
)

@Serializable
data class ConsoleCloseSessionResult(
	val closed: Boolean,
)

@Serializable
data class ConsoleRenameSessionResult(
	val renamed: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sessionLabel: String? = null,
)

@Serializable
data class ConsoleListDirsResult(
	val entries: List<String>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val truncated: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val path: String? = null,
)

@Serializable
data class BlobLease(
	val id: String,
	val generation: Long,
)

@Serializable
data class BlobBeginValue(
	val blobId: String,
	val size: Long,
	val ciphertextSize: Long,
	val ciphertextDigest: String,
	val epoch: Long,
	@EncodeDefault
	val kind: String = "blob_begin",
)

@Serializable
data class BlobChunkValue(
	@EncodeDefault
	val kind: String = "blob_chunk",
	val blobId: String,
	val lease: BlobLease,
	val offset: Long,
	val bytes: String,
	val final: Boolean,
)

@Serializable
data class BlobUploadStatusValue(
	@EncodeDefault
	val kind: String = "blob_upload_status",
	val blobId: String,
)

@Serializable
data class BlobFetchValue(
	@EncodeDefault
	val kind: String = "blob_fetch",
	val blobId: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val range: BlobRange? = null,
)

@Serializable
data class BlobBeginAnswer(
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lease: BlobLease? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val have: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class BlobChunkAnswer(
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val have: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val complete: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class BlobUploadStatusAnswer(
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val have: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lease: BlobLease? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val size: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val ciphertextSize: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val ciphertextDigest: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val epoch: Long? = null,
)

@Serializable
data class BlobFetchAnswer(
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val bytes: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val eof: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val epoch: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val offset: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val size: Long? = null,
)

@Serializable
data class CrossDomainListenResult(
	val listeningToken: String,
	val receiverOwnerSignPub: String,
	val receiverGatewaySignPub: String,
	val receiverGatewayBoxPub: String,
	val receiverDomainId: String,
	val receiverGatewayId: String,
	val expiresAt: Long,
)

@Serializable
data class CrossDomainRequestResult(
	val sas: String,
	val requesterOwnerSignPub: String,
	val receiverOwnerSignPub: String,
	val receiverDomainId: String,
	val receiverGatewayId: String,
	val receiverGatewaySignPub: String,
	val receiverGatewayBoxPub: String,
)

@Serializable
data class CrossDomainConfirmResult(
	val ok: Boolean,
)

@Serializable
data class CrossDomainCancelResult(
	val cancelled: Boolean,
)

@Serializable
data class CrossDomainListenStateResult(
	val pairingArrived: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val pin: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sas: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val friendOwnerSignPub: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val friendGatewaySignPub: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val friendGatewayBoxPub: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val friendDomainId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val friendGatewayId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val expiresAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val expired: Boolean? = null,
)

@Serializable
data class CrossDomainShareResult(
	val ok: Boolean,
)

@Serializable
data class CrossDomainUnshareResult(
	val ok: Boolean,
)

@Serializable
data class CrossDomainListSharesResult(
	val shares: List<CrossDomainShareEntry>,
)

@Serializable
data class CrossDomainListPeersResult(
	val peers: List<CrossDomainPeerEntry>,
)

@Serializable
data class CrossDomainUnlinkResult(
	val peersRemoved: Long,
	val sharesDropped: Long,
	val jobsExpired: Long,
)

@Serializable
data class PolicyBinding(
	@EncodeDefault
	val kind: String = "entry",
	val entryId: String,
)

@Serializable
data class AuthorizationPolicy(
	val id: String,
	val name: String,
	val binding: PolicyBinding,
	val selectorKeys: List<String>,
	val enabled: Boolean,
	val revision: Long,
)

@Serializable
data class PolicyRefusal(
	val code: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val example: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val key: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val policy: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val max: Long? = null,
)

@Serializable
data class ConsolePolicyListResult(
	val policies: List<AuthorizationPolicy>,
)

@Serializable
data class ConsolePolicyPutResult(
	val stored: Boolean,
	val revision: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val policy: AuthorizationPolicy? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: PolicyRefusal? = null,
)

@Serializable
data class ConsolePolicyDeleteResult(
	val deleted: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: PolicyRefusal? = null,
)

@Serializable
data class ConsoleSessionCutPlanResult(
	val planned: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val detail: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val keepAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val keepText: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val snapped: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val keptRows: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val foldedRows: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val keptBytes: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sourceBytes: Long? = null,
)

@Serializable
data class ConsoleSessionCutStartResult(
	val started: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val detail: String? = null,
)

@Serializable
data class DeviceRecord(
	val id: String,
	val name: String,
	val kind: String,
	val driver: String,
	val address: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val radio: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val definition: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val credential: String? = null,
	val revision: Long,
)

@Serializable
data class DeviceLiveState(
	val state: String,
	val readAt: Long,
)

@Serializable
data class DeviceScheduleRule(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val id: String? = null,
	val days: List<Boolean>,
	val time: String,
	val action: String,
	val enabled: Boolean,
)

@Serializable
data class DeviceSchedule(
	val enabled: Boolean,
	val rules: List<DeviceScheduleRule>,
)

@Serializable
data class KasaClock(
	val time: String,
	val zone: String,
)

@Serializable
data class KasaDeviceSettings(
	@EncodeDefault
	val driver: String = "kasa",
	val led: Boolean,
	val clock: KasaClock,
	val cloud: String,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("driver")
sealed class DeviceSettings {
	@Serializable
	@SerialName("kasa")
	data class Kasa(
		val led: Boolean,
		val clock: KasaClock,
		val cloud: String,
	) : DeviceSettings()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("key")
sealed class KasaSettingPut {
	@Serializable
	@SerialName("led")
	data class Led(
		val value: Boolean,
	) : KasaSettingPut()

	@Serializable
	@SerialName("cloud")
	data class Cloud(
		val value: String,
	) : KasaSettingPut()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("driver")
sealed class DeviceSettingPut {
	@Serializable
	@SerialName("kasa")
	data class Kasa(
		val setting: KasaSettingPut,
	) : DeviceSettingPut()
}

@Serializable
data class DeviceCandidate(
	val mac: String,
	val address: String,
	val alias: String,
	val model: String,
	val hardware: String,
	val firmware: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val driver: String? = null,
)

@Serializable
data class DeviceLanded(
	val done: Long,
	val total: Long,
)

@Serializable
data class DeviceRefusal(
	val code: String,
	val effect: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val landed: DeviceLanded? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val detail: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val record: DeviceRecord? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceListResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val records: List<DeviceRecord>,
		val revision: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val bluetooth: Boolean? = null,
	) : ConsoleDeviceListResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceListResult()
}

@Serializable(with = ConsoleDeviceReadResultSerializer::class)
sealed class ConsoleDeviceReadResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val state: DeviceLiveState,
		val schedule: DeviceSchedule,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val settings: DeviceSettings? = null,
	) : ConsoleDeviceReadResult()

	@Serializable
	@SerialName("sensor")
	data class Sensor(
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val model: String? = null,
		val readings: List<DeviceReading>,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val heardAt: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val stale: String? = null,
		val payloads: List<DeviceSensorPayload>,
	) : ConsoleDeviceReadResult()

	@Serializable
	@SerialName("camera")
	data class Camera(
		val state: DeviceLiveState,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val model: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val firmware: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val alias: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val motion: Boolean? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val person: Boolean? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val alarm: Boolean? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val sdCard: Boolean? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val lastAlarm: DeviceLastAlarm? = null,
	) : ConsoleDeviceReadResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceReadResult()

	/** Unknown member, preserved as sent. */
	data class Unknown(val kind: String, val raw: JsonObject) : ConsoleDeviceReadResult()
}

object ConsoleDeviceReadResultSerializer : KSerializer<ConsoleDeviceReadResult> {
	override val descriptor: SerialDescriptor = buildClassSerialDescriptor("ConsoleDeviceReadResult")

	override fun deserialize(decoder: Decoder): ConsoleDeviceReadResult {
		val input = decoder as? JsonDecoder ?: throw SerializationException("ConsoleDeviceReadResult reads JSON only")
		val raw = input.decodeJsonElement().jsonObject
		val body = JsonObject(raw - "kind")
		val kind = (raw["kind"] as? JsonPrimitive)?.contentOrNull
		return try {
			when (kind) {
				"ok" -> input.json.decodeFromJsonElement(ConsoleDeviceReadResult.Ok.serializer(), body)
				"sensor" -> input.json.decodeFromJsonElement(ConsoleDeviceReadResult.Sensor.serializer(), body)
				"camera" -> input.json.decodeFromJsonElement(ConsoleDeviceReadResult.Camera.serializer(), body)
				"refused" -> input.json.decodeFromJsonElement(ConsoleDeviceReadResult.Refused.serializer(), body)
				else -> ConsoleDeviceReadResult.Unknown(kind ?: "", raw)
			}
		} catch (_: IllegalArgumentException) {
			// A known member this build cannot read whole.
			ConsoleDeviceReadResult.Unknown(kind ?: "", raw)
		}
	}

	override fun serialize(encoder: Encoder, value: ConsoleDeviceReadResult) {
		val output = encoder as? JsonEncoder ?: throw SerializationException("ConsoleDeviceReadResult writes JSON only")
		val element = when (value) {
			is ConsoleDeviceReadResult.Ok -> tagged("ok", output.json.encodeToJsonElement(ConsoleDeviceReadResult.Ok.serializer(), value))
			is ConsoleDeviceReadResult.Sensor -> tagged("sensor", output.json.encodeToJsonElement(ConsoleDeviceReadResult.Sensor.serializer(), value))
			is ConsoleDeviceReadResult.Camera -> tagged("camera", output.json.encodeToJsonElement(ConsoleDeviceReadResult.Camera.serializer(), value))
			is ConsoleDeviceReadResult.Refused -> tagged("refused", output.json.encodeToJsonElement(ConsoleDeviceReadResult.Refused.serializer(), value))
			is ConsoleDeviceReadResult.Unknown -> value.raw
		}
		output.encodeJsonElement(element)
	}

	private fun tagged(kind: String, body: JsonElement): JsonObject =
		JsonObject(mapOf("kind" to JsonPrimitive(kind)) + body.jsonObject)
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceReadingPostResult {
	@Serializable
	@SerialName("ok")
	data object Ok : ConsoleDeviceReadingPostResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceReadingPostResult()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceScanResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val candidates: List<DeviceCandidate>,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val nearby: List<DeviceNearby>? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val bluetooth: Boolean? = null,
	) : ConsoleDeviceScanResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceScanResult()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceHomeNetworkResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		@EncodeDefault(EncodeDefault.Mode.ALWAYS)
		val ssid: String? = null,
	) : ConsoleDeviceHomeNetworkResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceHomeNetworkResult()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceAddResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val record: DeviceRecord,
	) : ConsoleDeviceAddResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceAddResult()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceRenameResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val record: DeviceRecord,
	) : ConsoleDeviceRenameResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceRenameResult()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceRemoveResult {
	@Serializable
	@SerialName("ok")
	data object Ok : ConsoleDeviceRemoveResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceRemoveResult()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceSetResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val state: DeviceLiveState,
	) : ConsoleDeviceSetResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceSetResult()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceSchedulePutResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val schedule: DeviceSchedule,
	) : ConsoleDeviceSchedulePutResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceSchedulePutResult()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleDeviceSettingPutResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val settings: DeviceSettings,
	) : ConsoleDeviceSettingPutResult()

	@Serializable
	@SerialName("refused")
	data class Refused(
		val refusal: DeviceRefusal,
	) : ConsoleDeviceSettingPutResult()
}

@Serializable
data class ConsoleMcpListResult(
	val connections: List<McpConnectionRow>,
	val watches: List<McpWatchRow>,
)

@Serializable
data class ConsoleMcpConnectionResult(
	val stored: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val row: McpConnectionRow? = null,
)

@Serializable
data class ConsoleMcpConnectionRemoveResult(
	val removed: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
)

@Serializable
data class ConsoleMcpToolsResult(
	val tools: List<McpTool>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val failure: McpFailure? = null,
)

@Serializable
data class ConsoleMcpWatchResult(
	val stored: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val row: McpWatchRow? = null,
)

@Serializable
data class ConsoleMcpWatchRemoveResult(
	val removed: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
)

@Serializable
data class ConsoleMcpWatchReadResult(
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val row: McpWatchRow? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val result: JsonElement? = null,
)

@Serializable
data class ConsoleRadioSettingsResult(
	val restart: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val entryId: String? = null,
	val revision: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val last: RadioLastRepair? = null,
)

@Serializable
data class ConsoleRadioSettingsPutResult(
	val stored: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
	val settings: ConsoleRadioSettingsResult,
)

@Serializable
data class ConsoleDescribeResult(
	val description: ConsoleDescription,
	val registryHash: String,
)

@Serializable
data class ConsoleIds(
	val devices: List<ConsoleDeviceIds>,
	val fields: List<ConsoleLabelledId>,
	val automations: List<ConsoleLabelledId>,
	val sources: List<ConsoleLabelledId>,
	val definitions: List<String>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val watches: List<String>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val connections: List<ConsoleConnectionIds>? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class ConsoleEvalResult {
	@Serializable
	@SerialName("ok")
	data class Ok(
		val results: List<ConsoleResultItem>,
		val registryHash: String,
	) : ConsoleEvalResult()

	@Serializable
	@SerialName("error")
	data class Error(
		val issue: ConsoleIssue,
		val registryHash: String,
	) : ConsoleEvalResult()
}

@Serializable
data class AssistantSource(
	val id: String,
	val label: String,
	val grants: List<String>,
	val unread: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val capped: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lastSuccessAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val nextPollAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val backoff: AssistantWatcherBackoff? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val stopped: String? = null,
	val fieldSpecs: List<AssistantFieldSpec>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val secret: String? = null,
	val actions: List<AssistantActionDescriptor>,
	val enabled: Boolean,
	val triggers: Boolean,
)

@Serializable
data class ConsoleAssistantStateResult(
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val workdir: String? = null,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val team: String? = null,
	val sources: List<AssistantSource>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val approveEverySend: Boolean? = null,
	val temperatureUnit: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val checkIns: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val integrations: List<AssistantIntegration>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val offered: List<String>? = null,
)

@Serializable
data class AutomationCondition(
	val field: String,
	val operator: String,
	val value: JsonElement,
)

@Serializable(with = AutomationTriggerSerializer::class)
sealed class AutomationTrigger {
	@Serializable
	@SerialName("event")
	data class Event(
		val source: String,
		val conditions: List<AutomationCondition>,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val coolDownSec: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val quietSec: Long? = null,
	) : AutomationTrigger()

	@Serializable
	@SerialName("value")
	data class Value(
		val field: String,
		val becomes: JsonElement,
		val coolDownSec: Long,
	) : AutomationTrigger()

	@Serializable
	@SerialName("crossing")
	data class Crossing(
		val device: String,
		val measure: String,
		val direction: String,
		val threshold: Double,
		val deadZone: Double,
		val coolDownSec: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val holdSec: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val quietSec: Long? = null,
	) : AutomationTrigger()

	@Serializable
	@SerialName("expression")
	data class Expression(
		val source: String,
		val type: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val band: ExpressionBand? = null,
		val coolDownSec: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val holdSec: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val quietSec: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val unit: String? = null,
	) : AutomationTrigger()

	@Serializable
	@SerialName("time")
	data class Time(
		val time: String,
		val weekdays: List<Long>,
		val zone: String,
	) : AutomationTrigger()

	@Serializable
	@SerialName("interval")
	data class Interval(
		val everyMin: Long,
	) : AutomationTrigger()

	/** Unknown member, preserved as sent. */
	data class Unknown(val kind: String, val raw: JsonObject) : AutomationTrigger()
}

object AutomationTriggerSerializer : KSerializer<AutomationTrigger> {
	override val descriptor: SerialDescriptor = buildClassSerialDescriptor("AutomationTrigger")

	override fun deserialize(decoder: Decoder): AutomationTrigger {
		val input = decoder as? JsonDecoder ?: throw SerializationException("AutomationTrigger reads JSON only")
		val raw = input.decodeJsonElement().jsonObject
		val body = JsonObject(raw - "kind")
		val kind = (raw["kind"] as? JsonPrimitive)?.contentOrNull
		return try {
			when (kind) {
				"event" -> input.json.decodeFromJsonElement(AutomationTrigger.Event.serializer(), body)
				"value" -> input.json.decodeFromJsonElement(AutomationTrigger.Value.serializer(), body)
				"crossing" -> input.json.decodeFromJsonElement(AutomationTrigger.Crossing.serializer(), body)
				"expression" -> input.json.decodeFromJsonElement(AutomationTrigger.Expression.serializer(), body)
				"time" -> input.json.decodeFromJsonElement(AutomationTrigger.Time.serializer(), body)
				"interval" -> input.json.decodeFromJsonElement(AutomationTrigger.Interval.serializer(), body)
				else -> AutomationTrigger.Unknown(kind ?: "", raw)
			}
		} catch (_: IllegalArgumentException) {
			// A known member this build cannot read whole.
			AutomationTrigger.Unknown(kind ?: "", raw)
		}
	}

	override fun serialize(encoder: Encoder, value: AutomationTrigger) {
		val output = encoder as? JsonEncoder ?: throw SerializationException("AutomationTrigger writes JSON only")
		val element = when (value) {
			is AutomationTrigger.Event -> tagged("event", output.json.encodeToJsonElement(AutomationTrigger.Event.serializer(), value))
			is AutomationTrigger.Value -> tagged("value", output.json.encodeToJsonElement(AutomationTrigger.Value.serializer(), value))
			is AutomationTrigger.Crossing -> tagged("crossing", output.json.encodeToJsonElement(AutomationTrigger.Crossing.serializer(), value))
			is AutomationTrigger.Expression -> tagged("expression", output.json.encodeToJsonElement(AutomationTrigger.Expression.serializer(), value))
			is AutomationTrigger.Time -> tagged("time", output.json.encodeToJsonElement(AutomationTrigger.Time.serializer(), value))
			is AutomationTrigger.Interval -> tagged("interval", output.json.encodeToJsonElement(AutomationTrigger.Interval.serializer(), value))
			is AutomationTrigger.Unknown -> value.raw
		}
		output.encodeJsonElement(element)
	}

	private fun tagged(kind: String, body: JsonElement): JsonObject =
		JsonObject(mapOf("kind" to JsonPrimitive(kind)) + body.jsonObject)
}

@Serializable(with = AutomationActionSerializer::class)
sealed class AutomationAction {
	@Serializable
	@SerialName("tell_assistant")
	data class TellAssistant(
		val `when`: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val message: String? = null,
	) : AutomationAction()

	@Serializable
	@SerialName("device_set")
	data class DeviceSet(
		val device: String,
		val verb: String,
	) : AutomationAction()

	@Serializable
	@SerialName("ifttt_trigger")
	data class IftttTrigger(
		val event: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val value1: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val value2: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val value3: String? = null,
	) : AutomationAction()

	@Serializable
	@SerialName("mcp_call")
	data class McpCall(
		val connection: String,
		val tool: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val args: JsonElement? = null,
	) : AutomationAction()

	@Serializable
	@SerialName("run_function")
	data class RunFunction(
		val function: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val args: JsonObject? = null,
	) : AutomationAction()

	/** Unknown member, preserved as sent. */
	data class Unknown(val kind: String, val raw: JsonObject) : AutomationAction()
}

object AutomationActionSerializer : KSerializer<AutomationAction> {
	override val descriptor: SerialDescriptor = buildClassSerialDescriptor("AutomationAction")

	override fun deserialize(decoder: Decoder): AutomationAction {
		val input = decoder as? JsonDecoder ?: throw SerializationException("AutomationAction reads JSON only")
		val raw = input.decodeJsonElement().jsonObject
		val body = JsonObject(raw - "kind")
		val kind = (raw["kind"] as? JsonPrimitive)?.contentOrNull
		return try {
			when (kind) {
				"tell_assistant" -> input.json.decodeFromJsonElement(AutomationAction.TellAssistant.serializer(), body)
				"device_set" -> input.json.decodeFromJsonElement(AutomationAction.DeviceSet.serializer(), body)
				"ifttt_trigger" -> input.json.decodeFromJsonElement(AutomationAction.IftttTrigger.serializer(), body)
				"mcp_call" -> input.json.decodeFromJsonElement(AutomationAction.McpCall.serializer(), body)
				"run_function" -> input.json.decodeFromJsonElement(AutomationAction.RunFunction.serializer(), body)
				else -> AutomationAction.Unknown(kind ?: "", raw)
			}
		} catch (_: IllegalArgumentException) {
			// A known member this build cannot read whole.
			AutomationAction.Unknown(kind ?: "", raw)
		}
	}

	override fun serialize(encoder: Encoder, value: AutomationAction) {
		val output = encoder as? JsonEncoder ?: throw SerializationException("AutomationAction writes JSON only")
		val element = when (value) {
			is AutomationAction.TellAssistant -> tagged("tell_assistant", output.json.encodeToJsonElement(AutomationAction.TellAssistant.serializer(), value))
			is AutomationAction.DeviceSet -> tagged("device_set", output.json.encodeToJsonElement(AutomationAction.DeviceSet.serializer(), value))
			is AutomationAction.IftttTrigger -> tagged("ifttt_trigger", output.json.encodeToJsonElement(AutomationAction.IftttTrigger.serializer(), value))
			is AutomationAction.McpCall -> tagged("mcp_call", output.json.encodeToJsonElement(AutomationAction.McpCall.serializer(), value))
			is AutomationAction.RunFunction -> tagged("run_function", output.json.encodeToJsonElement(AutomationAction.RunFunction.serializer(), value))
			is AutomationAction.Unknown -> value.raw
		}
		output.encodeJsonElement(element)
	}

	private fun tagged(kind: String, body: JsonElement): JsonObject =
		JsonObject(mapOf("kind" to JsonPrimitive(kind)) + body.jsonObject)
}

@Serializable
data class Automation(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val label: String? = null,
	val enabled: Boolean,
	val trigger: AutomationTrigger,
	@property:OpensWalk
	val actions: List<AutomationAction>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val retryForMin: Long? = null,
)

@Serializable
data class FunctionParam(
	val name: String,
	val type: String,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class StepArg {
	@Serializable
	@SerialName("literal")
	data class Literal(
		val value: JsonElement,
	) : StepArg()

	@Serializable
	@SerialName("expression")
	data class Expression(
		val text: String,
	) : StepArg()
}

@Serializable(with = FunctionStepSerializer::class)
sealed class FunctionStep {
	@Serializable
	@SerialName("action")
	data class Action(
		val action: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val `as`: String? = null,
		val args: JsonObject,
	) : FunctionStep()

	@Serializable
	@SerialName("if")
	data class If(
		val condition: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val steps: List<FunctionStep>? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val `else`: List<FunctionStep>? = null,
	) : FunctionStep()

	@Serializable
	@SerialName("switch")
	data class Switch(
		val subject: String,
		val cases: List<SwitchCase>,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val default: List<FunctionStep>? = null,
	) : FunctionStep()

	@Serializable
	@SerialName("try")
	data class Try(
		val steps: List<FunctionStep>,
		val catch: List<FunctionStep>,
	) : FunctionStep()

	@Serializable
	@SerialName("parallel")
	data class Parallel(
		val steps: List<FunctionStep>,
	) : FunctionStep()

	@Serializable
	@SerialName("start")
	data class Start(
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val `as`: String? = null,
		val steps: List<FunctionStep>,
	) : FunctionStep()

	@Serializable
	@SerialName("await")
	data class Await(
		val task: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val `as`: String? = null,
	) : FunctionStep()

	@Serializable
	@SerialName("loop")
	data class Loop(
		val mode: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val condition: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val init: LoopAssign? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val increment: LoopAssign? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val name: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val list: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val steps: List<FunctionStep>? = null,
	) : FunctionStep()

	@Serializable
	@SerialName("break")
	data object Break : FunctionStep()

	@Serializable
	@SerialName("continue")
	data object Continue : FunctionStep()

	@Serializable
	@SerialName("return")
	data object Return : FunctionStep()

	@Serializable
	@SerialName("throw")
	data class Throw(
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val text: String? = null,
	) : FunctionStep()

	@Serializable
	@SerialName("variable")
	data class Variable(
		val name: String,
		val value: StepArg,
	) : FunctionStep()

	@Serializable
	@SerialName("wait")
	data class Wait(
		val minutes: StepArg,
	) : FunctionStep()

	@Serializable
	@SerialName("comment")
	data class Comment(
		val text: String,
	) : FunctionStep()

	@Serializable
	@SerialName("unparsed")
	data class Unparsed(
		val source: String,
	) : FunctionStep()

	@Serializable
	@SerialName("run_function")
	data class RunFunction(
		val function: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val args: JsonObject? = null,
	) : FunctionStep()

	/** Unknown member, preserved as sent. */
	data class Unknown(val kind: String, val raw: JsonObject) : FunctionStep()
}

object FunctionStepSerializer : KSerializer<FunctionStep> {
	override val descriptor: SerialDescriptor = buildClassSerialDescriptor("FunctionStep")

	override fun deserialize(decoder: Decoder): FunctionStep {
		val input = decoder as? JsonDecoder ?: throw SerializationException("FunctionStep reads JSON only")
		val raw = input.decodeJsonElement().jsonObject
		val body = JsonObject(raw - "kind")
		val kind = (raw["kind"] as? JsonPrimitive)?.contentOrNull
		return try {
			when (kind) {
				"action" -> input.json.decodeFromJsonElement(FunctionStep.Action.serializer(), body)
				"if" -> input.json.decodeFromJsonElement(FunctionStep.If.serializer(), body)
				"switch" -> input.json.decodeFromJsonElement(FunctionStep.Switch.serializer(), body)
				"try" -> input.json.decodeFromJsonElement(FunctionStep.Try.serializer(), body)
				"parallel" -> input.json.decodeFromJsonElement(FunctionStep.Parallel.serializer(), body)
				"start" -> input.json.decodeFromJsonElement(FunctionStep.Start.serializer(), body)
				"await" -> input.json.decodeFromJsonElement(FunctionStep.Await.serializer(), body)
				"loop" -> input.json.decodeFromJsonElement(FunctionStep.Loop.serializer(), body)
				"break" -> input.json.decodeFromJsonElement(FunctionStep.Break.serializer(), body)
				"continue" -> input.json.decodeFromJsonElement(FunctionStep.Continue.serializer(), body)
				"return" -> input.json.decodeFromJsonElement(FunctionStep.Return.serializer(), body)
				"throw" -> input.json.decodeFromJsonElement(FunctionStep.Throw.serializer(), body)
				"variable" -> input.json.decodeFromJsonElement(FunctionStep.Variable.serializer(), body)
				"wait" -> input.json.decodeFromJsonElement(FunctionStep.Wait.serializer(), body)
				"comment" -> input.json.decodeFromJsonElement(FunctionStep.Comment.serializer(), body)
				"unparsed" -> input.json.decodeFromJsonElement(FunctionStep.Unparsed.serializer(), body)
				"run_function" -> input.json.decodeFromJsonElement(FunctionStep.RunFunction.serializer(), body)
				else -> FunctionStep.Unknown(kind ?: "", raw)
			}
		} catch (_: IllegalArgumentException) {
			// A known member this build cannot read whole.
			FunctionStep.Unknown(kind ?: "", raw)
		}
	}

	override fun serialize(encoder: Encoder, value: FunctionStep) {
		val output = encoder as? JsonEncoder ?: throw SerializationException("FunctionStep writes JSON only")
		val element = when (value) {
			is FunctionStep.Action -> tagged("action", output.json.encodeToJsonElement(FunctionStep.Action.serializer(), value))
			is FunctionStep.If -> tagged("if", output.json.encodeToJsonElement(FunctionStep.If.serializer(), value))
			is FunctionStep.Switch -> tagged("switch", output.json.encodeToJsonElement(FunctionStep.Switch.serializer(), value))
			is FunctionStep.Try -> tagged("try", output.json.encodeToJsonElement(FunctionStep.Try.serializer(), value))
			is FunctionStep.Parallel -> tagged("parallel", output.json.encodeToJsonElement(FunctionStep.Parallel.serializer(), value))
			is FunctionStep.Start -> tagged("start", output.json.encodeToJsonElement(FunctionStep.Start.serializer(), value))
			is FunctionStep.Await -> tagged("await", output.json.encodeToJsonElement(FunctionStep.Await.serializer(), value))
			is FunctionStep.Loop -> tagged("loop", output.json.encodeToJsonElement(FunctionStep.Loop.serializer(), value))
			is FunctionStep.Break -> tagged("break", output.json.encodeToJsonElement(FunctionStep.Break.serializer(), value))
			is FunctionStep.Continue -> tagged("continue", output.json.encodeToJsonElement(FunctionStep.Continue.serializer(), value))
			is FunctionStep.Return -> tagged("return", output.json.encodeToJsonElement(FunctionStep.Return.serializer(), value))
			is FunctionStep.Throw -> tagged("throw", output.json.encodeToJsonElement(FunctionStep.Throw.serializer(), value))
			is FunctionStep.Variable -> tagged("variable", output.json.encodeToJsonElement(FunctionStep.Variable.serializer(), value))
			is FunctionStep.Wait -> tagged("wait", output.json.encodeToJsonElement(FunctionStep.Wait.serializer(), value))
			is FunctionStep.Comment -> tagged("comment", output.json.encodeToJsonElement(FunctionStep.Comment.serializer(), value))
			is FunctionStep.Unparsed -> tagged("unparsed", output.json.encodeToJsonElement(FunctionStep.Unparsed.serializer(), value))
			is FunctionStep.RunFunction -> tagged("run_function", output.json.encodeToJsonElement(FunctionStep.RunFunction.serializer(), value))
			is FunctionStep.Unknown -> value.raw
		}
		output.encodeJsonElement(element)
	}

	private fun tagged(kind: String, body: JsonElement): JsonObject =
		JsonObject(mapOf("kind" to JsonPrimitive(kind)) + body.jsonObject)
}

@Serializable
data class AutomationFunction(
	val name: String,
	val params: List<FunctionParam>,
	@property:OpensWalk
	val steps: List<FunctionStep>,
)

@Serializable
data class CarriedAutomation(
	val id: String,
	val automation: Automation,
)

@Serializable
data class CarriedFunction(
	val id: String,
	val function: AutomationFunction,
)

@Serializable
data class AutomationRow(
	val id: String,
	val revision: Long,
	val automation: Automation,
	val sentence: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val invalid: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lastRanAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val nextRunAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lastRun: AutomationLastRun? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val errors: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val warnings: Long? = null,
)

@Serializable
data class FunctionReads(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val variables: List<String>? = null,
	val eventFields: List<String>,
)

@Serializable
data class AutomationFunctionRow(
	val id: String,
	val revision: Long,
	val function: AutomationFunction,
	val users: List<String>,
	val runBy: List<String>,
	val moves: Boolean,
	val reads: FunctionReads,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val invalid: String? = null,
)

@Serializable
data class ConsoleAutomationListResult(
	val automations: List<AutomationRow>,
	val serves: AutomationServes,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val functions: List<AutomationFunctionRow>? = null,
)

@Serializable
data class ConsoleAutomationPutResult(
	val stored: Boolean,
	val revision: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val row: AutomationRow? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val confirm: List<String>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val placeholder: AutomationPlaceholderSpan? = null,
)

@Serializable
data class ConsoleAutomationDeleteResult(
	val deleted: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class ConsoleAutomationPreviewResult(
	val matched: Long,
	val of: Long,
	val matches: List<AutomationPreviewMatch>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val variables: List<AutomationPreviewVariable>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val filled: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val placeholder: AutomationPreviewPlaceholder? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val expression: AutomationExpressionPreview? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val condition: AutomationPreviewCondition? = null,
)

@Serializable
data class ConsoleAutomationRunResult(
	val ran: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("as")
sealed class AutomationSaveFunction {
	@Serializable
	@SerialName("edit")
	data class Edit(
		val id: String,
		val body: AutomationFunction,
		val base: Long,
	) : AutomationSaveFunction()

	@Serializable
	@SerialName("copy")
	data class Copy(
		val from: String,
		val fromBase: Long,
		val body: AutomationFunction,
	) : AutomationSaveFunction()
}

@Serializable
data class AutomationSaveRefusal(
	val code: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val record: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val revision: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val kind: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val max: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val path: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val step: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val param: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val labels: List<String>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val id: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val line: String? = null,
)

@Serializable
data class ConsoleAutomationSaveResult(
	val stored: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val automation: AutomationRow? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val function: AutomationFunctionRow? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val runFunctions: List<AutomationFunctionRow>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: AutomationSaveRefusal? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val issues: List<AutomationIssue>? = null,
)

@Serializable
data class ConsoleAutomationCheckResult(
	val ready: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: AutomationSaveRefusal? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reads: FunctionReads? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val issues: List<AutomationIssue>? = null,
)

@Serializable
data class ConsoleScriptPrintResult(
	val text: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val readOnly: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val variables: List<ScriptVariable>? = null,
	val types: List<ScriptType>,
	val statements: List<ScriptStatement>,
)

@Serializable
data class ConsoleScriptParseResult(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val steps: List<FunctionStep>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val issues: List<ScriptIssue>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val variables: List<ScriptVariable>? = null,
	val types: List<ScriptType>,
	val statements: List<ScriptStatement>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val placed: ScriptSpan? = null,
)

@Serializable
data class AssistantHomeCarriedWatcher(
	val id: String,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val grant: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val enabled: Boolean? = null,
)

@Serializable
data class AssistantHomeCarried(
	val approveEverySend: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val temperatureUnit: String? = null,
	val watchers: List<AssistantHomeCarriedWatcher>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val automations: List<CarriedAutomation>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val functions: List<CarriedFunction>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val integrations: List<AssistantHomeCarriedIntegration>? = null,
)

@Serializable
data class AssistantHomeSealed(
	val workdirPath: String,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val carried: AssistantHomeCarried? = null,
)

@Serializable
data class AssistantHomeRecord(
	val version: Long,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val gatewayId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val sealed: ContentEnvelope? = null,
)

@Serializable
data class AssistantHomeReport(
	val version: Long,
	val gatewayId: String,
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class AssistantHomeReadValue(
	@EncodeDefault
	val kind: String = "assistant_home_read",
)

@Serializable
data class AssistantHomeReadResult(
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val record: AssistantHomeRecord? = null,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val report: AssistantHomeReport? = null,
)

@Serializable
data class AssistantHomePutValue(
	@EncodeDefault
	val kind: String = "assistant_home_put",
	val baseVersion: Long,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val gatewayId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val sealed: ContentEnvelope? = null,
)

@Serializable
data class AssistantHomePutResult(
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val record: AssistantHomeRecord? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
)

@Serializable
data class AssistantRuleCondition(
	val field: String,
	val operator: String,
	val value: JsonElement,
)

@Serializable
data class AssistantFieldOption(
	val value: String,
	val label: String,
)

@Serializable(with = AssistantFieldSpecSerializer::class)
sealed class AssistantFieldSpec {
	@Serializable
	@SerialName("enumeration")
	data class Enumeration(
		val field: String,
		val label: String,
		val options: List<AssistantFieldOption>,
	) : AssistantFieldSpec()

	@Serializable
	@SerialName("text")
	data class Text(
		val field: String,
		val label: String,
	) : AssistantFieldSpec()

	@Serializable
	@SerialName("number")
	data class Number(
		val field: String,
		val label: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val unit: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val decimals: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val min: Double? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val max: Double? = null,
	) : AssistantFieldSpec()

	@Serializable
	@SerialName("bytes")
	data class Bytes(
		val field: String,
		val label: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val maxLength: Long? = null,
	) : AssistantFieldSpec()

	/** Unknown member, preserved as sent. */
	data class Unknown(val kind: String, val raw: JsonObject) : AssistantFieldSpec()
}

object AssistantFieldSpecSerializer : KSerializer<AssistantFieldSpec> {
	override val descriptor: SerialDescriptor = buildClassSerialDescriptor("AssistantFieldSpec")

	override fun deserialize(decoder: Decoder): AssistantFieldSpec {
		val input = decoder as? JsonDecoder ?: throw SerializationException("AssistantFieldSpec reads JSON only")
		val raw = input.decodeJsonElement().jsonObject
		val body = JsonObject(raw - "kind")
		val kind = (raw["kind"] as? JsonPrimitive)?.contentOrNull
		return try {
			when (kind) {
				"enumeration" -> input.json.decodeFromJsonElement(AssistantFieldSpec.Enumeration.serializer(), body)
				"text" -> input.json.decodeFromJsonElement(AssistantFieldSpec.Text.serializer(), body)
				"number" -> input.json.decodeFromJsonElement(AssistantFieldSpec.Number.serializer(), body)
				"bytes" -> input.json.decodeFromJsonElement(AssistantFieldSpec.Bytes.serializer(), body)
				else -> AssistantFieldSpec.Unknown(kind ?: "", raw)
			}
		} catch (_: IllegalArgumentException) {
			// A known member this build cannot read whole.
			AssistantFieldSpec.Unknown(kind ?: "", raw)
		}
	}

	override fun serialize(encoder: Encoder, value: AssistantFieldSpec) {
		val output = encoder as? JsonEncoder ?: throw SerializationException("AssistantFieldSpec writes JSON only")
		val element = when (value) {
			is AssistantFieldSpec.Enumeration -> tagged("enumeration", output.json.encodeToJsonElement(AssistantFieldSpec.Enumeration.serializer(), value))
			is AssistantFieldSpec.Text -> tagged("text", output.json.encodeToJsonElement(AssistantFieldSpec.Text.serializer(), value))
			is AssistantFieldSpec.Number -> tagged("number", output.json.encodeToJsonElement(AssistantFieldSpec.Number.serializer(), value))
			is AssistantFieldSpec.Bytes -> tagged("bytes", output.json.encodeToJsonElement(AssistantFieldSpec.Bytes.serializer(), value))
			is AssistantFieldSpec.Unknown -> value.raw
		}
		output.encodeJsonElement(element)
	}

	private fun tagged(kind: String, body: JsonElement): JsonObject =
		JsonObject(mapOf("kind" to JsonPrimitive(kind)) + body.jsonObject)
}

@Serializable
data class AssistantSendFile(
	val digest: String,
	val filename: String,
	val mime: String,
	val size: Long,
)

@Serializable
data class AssistantSendIntent(
	val target: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val friendDomain: String? = null,
	val body: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val disposition: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val displayLabel: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val cli: String? = null,
	val createsSession: Boolean,
	val files: List<AssistantSendFile>,
)

@Serializable
data class AssistantSendRequest(
	val v: Long,
	val requestId: String,
	val sessionTarget: String,
	val deadlineAt: Long,
	val intent: AssistantSendIntent,
)

@Serializable
data class AssistantSendRetract(
	val requestId: String,
)

@Serializable
data class ConsoleAssistantSendAnswerResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class Provisioning(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val routerUrl: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val routerCertFp: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val appToken: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val namespace: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val service: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val port: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val device: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val conversationId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val pendingTenant: PendingTenantRef? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val enrollHandshake: EnrollHandshakeRef? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val deviceApprovalReach: String? = null,
)

@Serializable
data class SttsProviders(
	val providers: List<SttsProvider>,
)

@Serializable
data class Admission(
	val kind: String,
	val signPub: String,
	val boxPub: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val gatewayId: String? = null,
	val issuedAt: Long,
	val nonce: String,
)

@Serializable
data class SignedAdmission(
	val admission: Admission,
	val ownerSignPub: String,
	val signature: String,
)

@Serializable
data class Revocation(
	val signPub: String,
	val issuedAt: Long,
	val nonce: String,
)

@Serializable
data class SignedRevocation(
	val revocation: Revocation,
	val ownerSignPub: String,
	val signature: String,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class EnrollOp {
	@Serializable
	@SerialName("enroll_redeem")
	data class EnrollRedeem(
		val nonce: String,
		val ownerSignPub: String,
		val ownerBoxPub: String,
	) : EnrollOp()

	@Serializable
	@SerialName("submit_admission")
	data class SubmitAdmission(
		val admission: SignedAdmission,
	) : EnrollOp()

	@Serializable
	@SerialName("submit_revocation")
	data class SubmitRevocation(
		val revocation: SignedRevocation,
	) : EnrollOp()

	@Serializable
	@SerialName("submit_xdomain_link")
	data class SubmitXdomainLink(
		val edge: SignedXDomainLinkEdge,
	) : EnrollOp()

	@Serializable
	@SerialName("revoke_xdomain_link")
	data class RevokeXdomainLink(
		val revocation: SignedXDomainLinkRevocation,
	) : EnrollOp()

	@Serializable
	@SerialName("provision_tenant")
	data class ProvisionTenant(
		val provision: SignedProvisionTenant,
	) : EnrollOp()

	@Serializable
	@SerialName("remove_tenant")
	data class RemoveTenant(
		val removal: SignedRemoveTenant,
	) : EnrollOp()

	@Serializable
	@SerialName("set_display_name")
	data class SetDisplayName(
		val rename: SignedSetDisplayName,
	) : EnrollOp()

	@Serializable
	@SerialName("delete_domain")
	data class DeleteDomain(
		val deletion: SignedDeleteDomain,
	) : EnrollOp()
}

@Serializable
data class EnrollResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val error: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val outcome: String? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("step")
sealed class EnrollHandshakeOp {
	@Serializable
	@SerialName("commit")
	data class Commit(
		val handshakeId: String,
		val role: String,
		val commitment: String,
	) : EnrollHandshakeOp()

	@Serializable
	@SerialName("reveal")
	data class Reveal(
		val handshakeId: String,
		val role: String,
		val reveal: EnrollReveal,
	) : EnrollHandshakeOp()

	@Serializable
	@SerialName("cancel")
	data class Cancel(
		val handshakeId: String,
		val role: String,
	) : EnrollHandshakeOp()
}

@Serializable
data class EnrollHandshakeResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val error: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val peerCommitment: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val peerReveal: EnrollReveal? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("step")
sealed class ConsoleApprovalOp {
	@Serializable
	@SerialName("arm")
	data class Arm(
		val approvalId: String,
		val nonce: String,
	) : ConsoleApprovalOp()

	@Serializable
	@SerialName("join")
	data class Join(
		val approvalId: String,
		val nonce: String,
		val newSignPub: String,
		val newBoxPub: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val joinSig: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val device: String? = null,
	) : ConsoleApprovalOp()

	@Serializable
	@SerialName("poll")
	data class Poll(
		val approvalId: String,
	) : ConsoleApprovalOp()

	@Serializable
	@SerialName("approve")
	data class Approve(
		val approvalId: String,
		val sealed: SealedEnvelope,
	) : ConsoleApprovalOp()

	@Serializable
	@SerialName("fetch")
	data class Fetch(
		val approvalId: String,
		val nonce: String,
	) : ConsoleApprovalOp()

	@Serializable
	@SerialName("cancel")
	data class Cancel(
		val approvalId: String,
	) : ConsoleApprovalOp()
}

@Serializable
data class ConsoleApprovalResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val error: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val join: ConsoleApprovalJoin? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sealed: SealedEnvelope? = null,
)

@Serializable
data class PendingTenant(
	val domainId: String,
	val displayName: String,
	val nonce: String,
	val issuedAt: Long,
	val ttlMs: Long,
	val rooted: Boolean,
)

@Serializable
data class GatewayTransport(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val routerUrl: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val routerCertFp: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val bearer: String? = null,
)

@Serializable
data class GatewayBootstrapBundle(
	val nonce: String,
	val transport: GatewayTransport,
	val admission: SignedAdmission,
	val domain: DomainSnapshot,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val domainId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val contentKeys: List<KeyEnvelope>? = null,
)

@Serializable
data class GatewayBootstrapFrame(
	val v: Long,
	val signerSignPub: String,
	val sealed: SealedEnvelope,
)

@Serializable
data class GatewayBootstrapPutValue(
	@EncodeDefault
	val kind: String = "gateway_bootstrap_put",
	val pickupId: String,
	val gatewaySignPub: String,
	val frame: GatewayBootstrapFrame,
)

@Serializable
data class GatewayBootstrapPutResult(
	val held: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
)

@Serializable
data class GatewayBootstrapStatusValue(
	@EncodeDefault
	val kind: String = "gateway_bootstrap_status",
	val pickupId: String,
)

@Serializable
data class GatewayBootstrapStatusResult(
	val held: Boolean,
)

@Serializable
data class ContentEnvelope(
	val v: Long,
	val epoch: Long,
	val nonce: String,
	val ciphertext: String,
)

@Serializable
data class KeyEnvelope(
	val epoch: Long,
	val signerSignPub: String,
	val sealed: SealedEnvelope,
)

@Serializable
data class KeyRequest(
	val v: Long,
	val domainId: String,
	val requesterSignPub: String,
	val epochs: List<Long>,
	val at: Long,
	val nonce: String,
	val signature: String,
)

@Serializable
data class KeyGrant(
	val v: Long,
	val recipientSignPub: String,
	val envelope: KeyEnvelope,
	val at: Long,
)

@Serializable
data class KeyReceipt(
	val v: Long,
	val domainId: String,
	val recipientSignPub: String,
	val epoch: Long,
	val at: Long,
	val nonce: String,
	val signature: String,
)

@Serializable
data class KeyRequestOp(
	@EncodeDefault
	val kind: String = "key_request",
	val request: KeyRequest,
)

@Serializable
data class KeyGrantOp(
	@EncodeDefault
	val kind: String = "key_grant",
	val grant: KeyGrant,
)

@Serializable
data class KeyReceiptOp(
	@EncodeDefault
	val kind: String = "key_receipt",
	val receipt: KeyReceipt,
)

@Serializable
data class KeyReceiptsReadOp(
	@EncodeDefault
	val kind: String = "key_receipts_read",
)

@Serializable
data class KeyReceiptEntry(
	val recipientSignPub: String,
	val epoch: Long,
	val at: Long,
)

@Serializable
data class KeyReceiptsReadResult(
	val receipts: List<KeyReceiptEntry>,
)

@Serializable
data class SignedXDomainUntrust(
	val untrust: XDomainUntrust,
	val ownerSignPub: String,
	val signature: String,
)

@Serializable
data class RosterRequest(
	val signerSignPub: String,
	val proofAt: Long,
	val nonce: String,
	val proof: String,
)

@Serializable
data class RosterResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val error: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val members: List<RosterMember>? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("step")
sealed class TrustHandshakeOp {
	@Serializable
	@SerialName("arm")
	data class Arm(
		val rendezvousId: String,
		val initiatorOwnerSignPub: String,
		val targetOwnerSignPub: String,
		val commitment: String,
	) : TrustHandshakeOp()

	@Serializable
	@SerialName("join")
	data class Join(
		val rendezvousId: String,
		val joinerOwnerSignPub: String,
		val commitment: String,
	) : TrustHandshakeOp()

	@Serializable
	@SerialName("reveal")
	data class Reveal(
		val rendezvousId: String,
		val side: String,
		val reveal: EnrollReveal,
	) : TrustHandshakeOp()

	@Serializable
	@SerialName("cancel")
	data class Cancel(
		val rendezvousId: String,
	) : TrustHandshakeOp()
}

@Serializable
data class TrustHandshakeResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val error: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val peerCommitment: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val peerReveal: EnrollReveal? = null,
)

@Serializable
data class TrustPendingRequest(
	val signerSignPub: String,
	val proofAt: Long,
	val nonce: String,
	val proof: String,
)

@Serializable
data class TrustPendingResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val error: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val pending: List<TrustPendingEntry>? = null,
)

@Serializable
data class TransportRequest(
	val signerSignPub: String,
	val proofAt: Long,
	val nonce: String,
	val proof: String,
)

@Serializable
data class TransportResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val routerUrl: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val routerCertFp: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val bearer: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val error: String? = null,
)

@Serializable
data class OwnerOp(
	val v: Long,
	val domainId: String,
	val signerSignPub: String,
	val conversationId: String,
	val device: String,
	val opId: String,
	val at: Long,
	val nonce: String,
	val op: JsonObject,
	val signature: String,
)

@Serializable
data class GatewayValueOp(
	@EncodeDefault
	val kind: String = "gateway_value",
	val gatewayId: String,
	val value: ContentEnvelope,
)

@Serializable
data class PlaneLineage(
	val epoch: Long,
	val version: Long,
)

@Serializable
data class PlaneRead(
	val name: String,
	val lineage: PlaneLineage,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val payload: JsonElement? = null,
)

@Serializable
data class PlanesReadResult(
	val planes: List<PlaneRead>,
)

@Serializable
data class PlanesReadValue(
	@EncodeDefault
	val kind: String = "planes_read",
	val known: JsonObject,
)

@Serializable
data class InboxRow(
	val envelope: RowEnvelope,
	val producerSig: String,
	val body: JsonElement,
	val seq: Long,
	val acceptedAt: Long,
	val size: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val stamp: RowStamp? = null,
)

@Serializable
data class RowEnvelope(
	val origin: RowOrigin,
	val opKey: OpKey,
	val epoch: JsonElement,
	val kind: String,
	val contentRefs: List<String>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val recipient: RowRecipient? = null,
)

@Serializable
data class RowOrigin(
	val kind: String,
	val domainId: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val gatewayId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sessionId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val device: String? = null,
)

@Serializable
data class OpKey(
	val conversationId: String,
	val opId: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val hash: String? = null,
)

@Serializable
data class OpResultEnvelope(
	val opKey: OpKey,
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val result: JsonElement? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val seq: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class OwnerPresenceProjection(
	val plane: PresencePlane,
	val owner: OwnerFacts,
	val rows: List<TeamInfo>,
	val linked: List<CrossDomainPresenceEntry>,
	val roster: List<RosterEntry>,
	val coverage: DiscoverCoverage,
	val spawnPoints: List<GatewaySpawnPoints>,
)

@Serializable
data class FriendPresenceProjection(
	val plane: PresencePlane,
	val sessions: List<CrossDomainPresenceSession>,
)

@Serializable
data class RosterEntry(
	val gatewayId: String,
	val connected: Boolean,
	val incarnation: Long,
	val lastRegisteredAt: Long,
)

@Serializable
data class CrossDomainShareValue(
	val sessionTarget: String,
	val target: CrossDomainShareTarget,
)

@Serializable
data class CrossDomainUnshareValue(
	val sessionTarget: String,
	val target: CrossDomainShareTarget,
)

@Serializable
data class CrossDomainUnlinkValue(
	val domainId: String,
)

@Serializable
data class BoardStoredEntry(
	val clear: BoardEntryClear,
	val sealed: BoardEntrySealed,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class BoardActor {
	@Serializable
	@SerialName("owner")
	data object Owner : BoardActor()

	@Serializable
	@SerialName("session")
	data class Session(
		val session: BoardSession,
	) : BoardActor()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class BoardOp {
	@Serializable
	@SerialName("upsert")
	data class Upsert(
		val id: String,
		val state: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val parent: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val session: BoardSession? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val trashedAt: Long? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val attachments: List<BoardStateAttachment>? = null,
		val title: ContentEnvelope,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val body: ContentEnvelope? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val names: JsonObject? = null,
	) : BoardOp()

	@Serializable
	@SerialName("remove")
	data class Remove(
		val id: String,
	) : BoardOp()

	@Serializable
	@SerialName("set_state")
	data class SetState(
		val id: String,
		val state: String,
	) : BoardOp()

	@Serializable
	@SerialName("move")
	data class Move(
		val id: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val parent: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val index: Long? = null,
	) : BoardOp()

	@Serializable
	@SerialName("set_attachments")
	data class SetAttachments(
		val id: String,
		val attachments: List<BoardStateAttachment>,
	) : BoardOp()

	@Serializable
	@SerialName("set_session")
	data class SetSession(
		val id: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val session: BoardSession? = null,
	) : BoardOp()

	@Serializable
	@SerialName("trash")
	data class Trash(
		val id: String,
	) : BoardOp()

	@Serializable
	@SerialName("restore")
	data class Restore(
		val id: String,
	) : BoardOp()
}

@Serializable
data class BoardWrite(
	val ops: List<BoardOp>,
	val expectedRevision: Long,
)

@Serializable
data class BoardWriteResult(
	val outcome: String,
	val revision: Long,
	val entries: List<BoardStoredEntry>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val cascaded: List<BoardCascaded>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
)

@Serializable
data class BoardReadResult(
	val revision: Long,
	val entries: List<BoardStoredEntry>,
)

@Serializable
data class BoardObservationRow(
	val identity: String,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val pre: BoardStoredEntry? = null,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val post: BoardStoredEntry? = null,
)

@Serializable
data class VaultStoredEntry(
	val clear: VaultEntryClear,
	val sealed: VaultEntrySealed,
)

@Serializable
data class VaultPut(
	val id: String,
	val expectedRevision: Long,
	val sealed: VaultEntrySealed,
)

@Serializable
data class VaultWriteResult(
	val outcome: String,
	val revision: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val entry: VaultStoredEntry? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: String? = null,
)

@Serializable
data class VaultListResult(
	val revision: Long,
	val since: Long,
	val entries: List<VaultStoredEntry>,
)

@Serializable
data class VaultListValue(
	@EncodeDefault
	val kind: String = "vault_list",
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sinceRevision: Long? = null,
)

@Serializable
data class VaultPutValue(
	@EncodeDefault
	val kind: String = "vault_put",
	val put: VaultPut,
)

@Serializable
data class VaultDeleteValue(
	@EncodeDefault
	val kind: String = "vault_delete",
	val id: String,
	val expectedRevision: Long,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class VaultRequest {
	@Serializable
	@SerialName("entry")
	data class Entry(
		val entryId: String,
		val v: Long,
		val requestId: String,
		val operation: String,
		val displayShape: String,
		val coveredShapes: List<String>,
		val sessionTarget: String,
		val deadlineAt: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val asker: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val policy: PolicyRef? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val replaces: String? = null,
	) : VaultRequest()

	@Serializable
	@SerialName("typed")
	data class Typed(
		val v: Long,
		val requestId: String,
		val operation: String,
		val displayShape: String,
		val coveredShapes: List<String>,
		val sessionTarget: String,
		val deadlineAt: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val asker: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val why: VaultTypedWhy? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val runsAnything: Boolean? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val cannotRemember: Boolean? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val answering: List<VaultAnswering>? = null,
	) : VaultRequest()
}

@Serializable
data class VaultRetract(
	val requestId: String,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("tier")
sealed class VaultGrant {
	@Serializable
	@SerialName("window")
	data class Window(
		val grantId: String,
		val entryId: String,
		val holder: VaultHolder,
		val displayShape: String,
		val coveredShapes: List<String>,
		val expiresAt: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val policy: PolicyRef? = null,
	) : VaultGrant()

	@Serializable
	@SerialName("session")
	data class Session(
		val grantId: String,
		val entryId: String,
		val holder: VaultHolder,
		val expiresAt: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val policy: PolicyRef? = null,
	) : VaultGrant()

	@Serializable
	@SerialName("standing")
	data class Standing(
		val grantId: String,
		val entryId: String,
		val holder: VaultHolder,
	) : VaultGrant()
}

@Serializable
data class ConsoleVaultAnswerResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: VaultAnswerRefusal? = null,
)

@Serializable
data class ConsoleVaultAnswerEntryResult(
	val ok: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val refusal: VaultAnswerRefusal? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val policyRefusal: PolicyRefusal? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val policy: AuthorizationPolicy? = null,
)

@Serializable
data class ConsoleVaultGrantsResult(
	val grants: List<VaultGrant>,
)

@Serializable
data class ConsoleVaultRevokeResult(
	val revoked: Boolean,
)

@Serializable
data class RunbookParameter(
	val name: String,
	val label: String,
	val kind: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val default: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val options: List<String>? = null,
)

@Serializable
data class Runbook(
	val id: String,
	val name: String,
	val body: String,
	val parameters: List<RunbookParameter>,
	val revision: Long,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class RunbookFireTarget {
	@Serializable
	@SerialName("new")
	data class New(
		val target: String,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val displayLabel: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val workdir: String? = null,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val cli: String? = null,
	) : RunbookFireTarget()

	@Serializable
	@SerialName("session")
	data class Session(
		val target: String,
	) : RunbookFireTarget()
}

@Serializable
data class ConsoleRunbookListResult(
	val runbooks: List<Runbook>,
)

@Serializable
data class ConsoleRunbookPutResult(
	val stored: Boolean,
	val revision: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val runbook: Runbook? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class ConsoleRunbookDeleteResult(
	val deleted: Boolean,
)

@Serializable
data class ConsoleRunbookPreviewResult(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val text: String? = null,
	val revision: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class ConsoleRunbookFireResult(
	val fired: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sessionId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val status: String? = null,
)

@Serializable
data class RoutineTarget(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val kind: String? = null,
	val spawn: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val workdir: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val cli: String? = null,
)

@Serializable
data class Routine(
	val id: String,
	val name: String,
	val weekdays: List<Long>,
	val weekInterval: Long,
	val startDate: String,
	val time: String,
	val zone: String,
	val runbookId: String,
	val approvedRevision: Long,
	val values: JsonObject,
	val target: RoutineTarget,
	val linkedEntries: List<String>,
	val enabled: Boolean,
	val revision: Long,
	val since: Long,
	val forgetAfterDays: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val incarnation: String? = null,
)

@Serializable
data class RoutineMiss(
	val occurrenceId: String,
	val scheduledAt: Long,
	val reason: String,
	val runnable: Boolean,
)

@Serializable
data class RoutineState(
	val routine: Routine,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val nextAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lastRanAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lastReadAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val missed: RoutineMiss? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reviewAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reviewReason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val waiting: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val attention: RoutineAttention? = null,
)

@Serializable
data class ConsoleRoutineListResult(
	val routines: List<RoutineState>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val zone: String? = null,
)

@Serializable
data class ConsoleRoutinePutResult(
	val stored: Boolean,
	val revision: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val routine: Routine? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class ConsoleRoutineDeleteResult(
	val deleted: Boolean,
)

@Serializable
data class ConsoleRoutineNextResult(
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val nextAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class ConsoleRoutineOccurrenceResult(
	val applied: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class ConsoleRoutineRunResult(
	val ran: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val occurrenceId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class ScheduledRecord(
	val target: ScheduledTarget,
	val fireAt: Long,
	val createdAt: Long,
	val opId: String,
	val sender: ScheduledSender,
	val files: List<String>,
	val body: ContentEnvelope,
	val state: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	val attempts: Long,
	val version: Long,
)

@Serializable
data class ScheduleSendValue(
	@EncodeDefault
	val kind: String = "schedule_send",
	val target: ScheduledTarget,
	val fireAt: Long,
	val opId: String,
	val files: List<String>,
	val body: ContentEnvelope,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val expectedVersion: Long? = null,
)

@Serializable
data class ScheduleCancelValue(
	@EncodeDefault
	val kind: String = "schedule_cancel",
	val target: ScheduledTarget,
	val expectedVersion: Long,
)

@Serializable
data class ScheduledResultRow(
	val opId: String,
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val seq: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	val body: ContentEnvelope,
)

@Serializable
data class CapabilitiesReport(
	@EncodeDefault
	val kind: String = "capabilities_report",
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val capabilities: List<EnabledPlugin>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val clientVersion: String? = null,
)

@Serializable
data class CapabilitySnapshot(
	val known: Boolean,
	val capabilities: List<EnabledPlugin>,
	val clientVersions: List<String>,
)

@Serializable
data class ReportRead(
	@EncodeDefault
	val kind: String = "report_read",
	val stream: String,
	val epoch: Long,
	val seq: Long,
	val at: Long,
)

@Serializable
data class ReadAnchorsResult(
	val version: ReadAnchorsVersion,
	val anchors: List<ReadAnchorWireEntry>,
)

@Serializable
data class WireFrame(
	val name: String,
	val params: JsonObject,
)

@Serializable
data class WireRequest(
	val method: String,
	val path: String,
	val headers: JsonObject,
	val body: String,
)

@Serializable
data class WirePhoneDecode(
	val decodeAs: String,
	val sealed: List<WireSealed>,
)

@Serializable
data class WireSealed(
	val path: String,
	val aadKind: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val decodeAs: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val plaintextOf: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val expectJson: JsonObject? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class VaultHolder {
	@Serializable
	@SerialName("session")
	data class Session(
		val sessionTarget: String,
	) : VaultHolder()

	@Serializable
	@SerialName("routine")
	data class Routine(
		val routineId: String,
	) : VaultHolder()

	@Serializable
	@SerialName("service")
	data class Service(
		val serviceId: String,
	) : VaultHolder()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("producer")
sealed class WireFixture {
	@Serializable
	@SerialName("ts")
	data class Ts(
		val composer: String,
		val case: String,
		val clock: Long,
		val inputs: JsonObject,
		val expect: JsonObject,
		val frame: WireFrame,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val phone: WirePhoneDecode? = null,
	) : WireFixture()

	@Serializable
	@SerialName("kotlin")
	data class Kotlin(
		val composer: String,
		val case: String,
		val clock: Long,
		val inputs: JsonObject,
		val expect: JsonObject,
		val request: WireRequest,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val sealed: List<WireSealed>? = null,
	) : WireFixture()
}

@Serializable
data class WireFixtureEntry(
	val file: String,
	val composer: String,
	val case: String,
	val peer: String,
)

@Serializable
data class WireManifest(
	val _comment: String,
	val fixtures: List<WireFixtureEntry>,
)

@Serializable
data class WorkspaceTreeEntry(
	val name: String,
	val directory: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val bytes: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val children: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lines: Long? = null,
)

@Serializable
data class WorkspaceTreeAnswer(
	@EncodeDefault
	val kind: String = "tree",
	val path: String,
	val root: String,
	val entries: List<WorkspaceTreeEntry>,
	val truncated: Boolean,
)

@Serializable
data class WorkspaceReadAnswer(
	@EncodeDefault
	val kind: String = "read",
	val path: String,
	val text: String,
	val lines: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val hash: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val readOnly: String? = null,
)

@Serializable
data class WorkspaceOutlineSymbol(
	val symbolId: String,
	val name: String,
	val symbolKind: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val containerId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val signature: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val startLine: Long? = null,
)

@Serializable
data class WorkspaceOutlineAnswer(
	@EncodeDefault
	val kind: String = "outline",
	val path: String,
	val symbols: List<WorkspaceOutlineSymbol>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lines: Long? = null,
	val root: String,
)

@Serializable
data class WorkspaceSymbolSourceAnswer(
	@EncodeDefault
	val kind: String = "symbolSource",
	val symbolId: String,
	val module: String,
	val name: String,
	val text: String,
	val startLine: Long,
	val endLine: Long,
	val spanHash: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val container: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val spans: List<List<Long>>? = null,
)

@Serializable
data class WorkspaceKnowledgeAnswer(
	@EncodeDefault
	val kind: String = "symbolKnowledge",
	val symbolId: String,
	val name: String,
	val symbolKind: String,
	val module: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val note: WorkspaceKnowledgeNote? = null,
	val facts: WorkspaceKnowledgeFacts,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val startLine: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val endLine: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val signature: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val documentation: String? = null,
)

@Serializable
data class WorkspaceSaveIssue(
	val kind: String,
	val detail: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val module: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val line: Long? = null,
)

@Serializable
data class WorkspaceSaveSpanAnswer(
	@EncodeDefault
	val kind: String = "saveSpan",
	val symbolId: String,
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val current: WorkspaceSymbolSourceAnswer? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val gone: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val joined: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val issues: List<WorkspaceSaveIssue>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class WorkspaceFileDestination {
	@Serializable
	@SerialName("absent")
	data object Absent : WorkspaceFileDestination()

	@Serializable
	@SerialName("replace")
	data class Replace(
		val expectedHash: String,
		val expectedIdentity: String,
	) : WorkspaceFileDestination()
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class WorkspaceFileMutation {
	@Serializable
	@SerialName("write")
	data class Write(
		val path: String,
		val expectedHash: String,
		val text: String,
	) : WorkspaceFileMutation()

	@Serializable
	@SerialName("create")
	data class Create(
		val path: String,
		val text: String,
	) : WorkspaceFileMutation()

	@Serializable
	@SerialName("delete")
	data class Delete(
		val path: String,
		val expectedHash: String,
		val expectedIdentity: String,
	) : WorkspaceFileMutation()

	@Serializable
	@SerialName("move")
	data class Move(
		val path: String,
		val expectedHash: String,
		val expectedIdentity: String,
		val to: String,
		val destination: WorkspaceFileDestination,
	) : WorkspaceFileMutation()

	@Serializable
	@SerialName("copy")
	data class Copy(
		val path: String,
		val expectedHash: String,
		val to: String,
		val destination: WorkspaceFileDestination,
	) : WorkspaceFileMutation()
}

@Serializable
data class WorkspaceFileMutationAnswer(
	@EncodeDefault
	val kind: String = "mutateFile",
	val path: String,
	val outcome: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val hash: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val gone: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class WorkspaceFileStateAnswer(
	@EncodeDefault
	val kind: String = "fileState",
	val path: String,
	val state: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val bytes: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val hash: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val identity: String? = null,
)

@Serializable
data class WorkspaceKnowledgeCounts(
	val uses: Long,
	val useFiles: Long,
	val dependents: Long,
	val dependentFiles: Long,
	val targets: Long,
	val boundTargets: Long,
	val references: Long,
	val members: Long,
	val supertypes: Long,
	val subtypes: Long,
	val comments: Long,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class WorkspaceFacet {
	@Serializable
	@SerialName("uses")
	data object Uses : WorkspaceFacet()

	@Serializable
	@SerialName("usesFrom")
	data object UsesFrom : WorkspaceFacet()

	@Serializable
	@SerialName("members")
	data object Members : WorkspaceFacet()

	@Serializable
	@SerialName("hierarchy")
	data object Hierarchy : WorkspaceFacet()

	@Serializable
	@SerialName("comments")
	data object Comments : WorkspaceFacet()

	@Serializable
	@SerialName("history")
	data object History : WorkspaceFacet()
}

@Serializable
data class WorkspaceFacetSymbol(
	val symbolId: String,
	val name: String,
	val symbolKind: String,
	val module: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val startLine: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val endLine: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val signature: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val signatureSpans: List<List<Long>>? = null,
)

@Serializable
data class WorkspaceFacetUse(
	val module: String,
	val line: Long,
	val startColumn: Long,
	val endColumn: Long,
	val name: String,
	val role: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val holder: WorkspaceFacetSymbol? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val topLevel: WorkspaceFacetSymbol? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val language: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val text: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val textStart: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val spans: List<Long>? = null,
)

@Serializable
data class WorkspaceFacetTarget(
	val name: String,
	val status: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val target: WorkspaceFacetSymbol? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	val uses: List<WorkspaceFacetUse>,
)

@Serializable
data class WorkspaceFacetType(
	val symbol: WorkspaceFacetSymbol,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val role: String? = null,
)

@Serializable
data class WorkspaceFacetUnboundType(
	val name: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val role: String? = null,
)

@Serializable
data class WorkspaceFacetComment(
	val text: String,
	val form: String,
	val line: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val holder: WorkspaceFacetSymbol? = null,
)

@Serializable
data class WorkspaceHistoryCommit(
	val hash: String,
	val at: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val author: String? = null,
	val subject: String,
	val added: Long,
	val removed: Long,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
@JsonClassDiscriminator("kind")
sealed class WorkspaceFacetAnswer {
	@Serializable
	@SerialName("uses")
	data class Uses(
		val rows: List<WorkspaceFacetUse>,
		val uses: Long,
		val plain: Long,
	) : WorkspaceFacetAnswer()

	@Serializable
	@SerialName("usesFrom")
	data class UsesFrom(
		val targets: List<WorkspaceFacetTarget>,
		val targetCount: Long,
		val references: Long,
		val plain: Long,
	) : WorkspaceFacetAnswer()

	@Serializable
	@SerialName("members")
	data class Members(
		val members: List<WorkspaceFacetSymbol>,
		val plain: Long,
	) : WorkspaceFacetAnswer()

	@Serializable
	@SerialName("hierarchy")
	data class Hierarchy(
		val subject: WorkspaceFacetSymbol,
		val supertypes: List<WorkspaceFacetType>,
		val ancestors: List<WorkspaceFacetSymbol>,
		val unbound: List<WorkspaceFacetUnboundType>,
		val subtypes: List<WorkspaceFacetType>,
		val supertypeCount: Long,
		val subtypeCount: Long,
	) : WorkspaceFacetAnswer()

	@Serializable
	@SerialName("comments")
	data class Comments(
		val comments: List<WorkspaceFacetComment>,
		val total: Long,
		@EncodeDefault(EncodeDefault.Mode.NEVER)
		val truncated: Boolean? = null,
	) : WorkspaceFacetAnswer()

	@Serializable
	@SerialName("history")
	data class History(
		val outcome: String,
		val module: String,
		val startLine: Long,
		val endLine: Long,
		val commits: List<WorkspaceHistoryCommit>,
		val truncated: Boolean,
	) : WorkspaceFacetAnswer()
}

@Serializable
data class WorkspaceSymbolFacetAnswer(
	@EncodeDefault
	val kind: String = "symbolFacet",
	val symbolId: String,
	val facet: WorkspaceFacetAnswer,
)

@Serializable
data class WorkspaceFileHistoryAnswer(
	@EncodeDefault
	val kind: String = "fileHistory",
	val path: String,
	val outcome: String,
	val commits: List<WorkspaceHistoryCommit>,
	val count: Long,
	val added: Long,
	val removed: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val firstSeen: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lastTouched: Long? = null,
	val truncated: Boolean,
)

@Serializable
data class WorkspaceTooLargeAnswer(
	@EncodeDefault
	val kind: String = "tooLarge",
	val rows: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val bytes: Long? = null,
)

@Serializable
data class WorkspacePaintTextAnswer(
	@EncodeDefault
	val kind: String = "paintText",
	val path: String,
	val textHash: String,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val spans: List<List<Long>>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
)

@Serializable
data class PhoneCalendarEvent(
	val id: String,
	val title: String,
	val start: String,
	val end: String,
	val allDay: Boolean,
	val daysUntil: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val location: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val calendar: String? = null,
)

@Serializable
data class PhoneNotification(
	val id: String,
	val app: String,
	val `package`: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val title: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val text: String? = null,
	val postedAt: String,
	val replyable: Boolean,
)

@Serializable
data class LaunchableApp(
	val label: String,
	val `package`: String,
)

@Serializable
data class RefFileMeta(
	val refPath: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val segments: List<RefSegmentMeta>? = null,
	val keys: List<RefKeyMeta>,
)

@Serializable
data class RefSegmentMeta(
	val startLine: Long,
	val lineCount: Long,
)

@Serializable
data class RefKeyMeta(
	val key: String,
	val startLine: Long,
	val endLine: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val span: RefSpanMeta? = null,
	val quality: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val ambiguous: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val matchCount: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val spanHash: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val symbolId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val symbolStartLine: Long? = null,
)

@Serializable
data class RefSpanMeta(
	val startLine: Long,
	val startColumn: Long,
	val endLine: Long,
	val endColumn: Long,
)

@Serializable
data class AssistantRecordThread(
	val threadId: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val title: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val url: String? = null,
	val outcome: String,
)

@Serializable
data class SignedXDomainLink(
	val link: XDomainLink,
	val ownerSignPub: String,
	val signature: String,
)

@Serializable
data class XDomainLink(
	val myOwnerSignPub: String,
	val peerOwnerSignPub: String,
	val peerDomainId: String,
	val peerGatewayId: String,
	val peerSignPub: String,
	val peerBoxPub: String,
	val issuedAt: Long,
	val nonce: String,
)

@Serializable
data class VaultRemember(
	val policyId: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val name: String? = null,
)

@Serializable
data class DeviceAdvert(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val name: String? = null,
	val data: JsonObject,
	val services: List<String>,
)

@Serializable
data class DeviceCameraCredential(
	val admin: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val media: DeviceMediaAccount? = null,
)

@Serializable
data class DeviceMediaAccount(
	val username: String,
	val password: String,
)

@Serializable
data class McpConnection(
	val name: String,
	val url: String,
	val header: String,
	val scheme: String,
)

@Serializable
data class McpWatch(
	val name: String,
	val connection: String,
	val tool: String,
	val args: JsonObject,
	val everyMin: Long,
)

@Serializable
data class ConsoleVariable(
	val value: JsonElement,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val type: String? = null,
)

@Serializable
data class ExpressionBand(
	val direction: String,
	val threshold: Double,
	val deadZone: Double,
)

@Serializable
data class SwitchCase(
	val values: List<String>,
	val steps: List<FunctionStep>,
)

@Serializable
data class LoopAssign(
	val name: String,
	val value: StepArg,
)

@Serializable
data class AutomationSaveRunFunction(
	val id: String,
	val body: AutomationFunction,
	val base: Long,
)

@Serializable
data class ScriptFunction(
	val id: String,
	val name: String,
	val params: List<FunctionParam>,
)

@Serializable
data class ScriptPlaceRequest(
	val step: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val param: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val start: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val end: Long? = null,
)

@Serializable
data class DomainSnapshot(
	val ownerSignPub: String,
	val admissions: List<SignedAdmission>,
	val revocations: List<SignedRevocation>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val displayName: String? = null,
)

@Serializable
data class PresenceVersion(
	val gateway: String,
	val epoch: Long,
	val version: Long,
)

@Serializable
data class CrossDomainPeerEntry(
	val domainId: String,
	val gatewayId: String,
	val ownerSignPub: String,
)

@Serializable
data class LinkedPeersVersion(
	val epoch: Long,
	val version: Long,
)

@Serializable
data class ReadAnchorWireEntry(
	val stream: String,
	val epoch: Long,
	val seq: Long,
	val at: Long,
)

@Serializable
data class ReadAnchorsVersion(
	val epoch: Long,
	val version: Long,
)

@Serializable
data class BoardEntry(
	val id: String,
	val title: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val body: String? = null,
	val state: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val parent: String? = null,
	val rank: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sessionId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val session: BoardSession? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val trashedAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val attachments: List<BoardAttachment>? = null,
)

@Serializable
data class BoardSession(
	val domainId: String,
	val gatewayId: String,
	val sessionId: String,
)

@Serializable
data class BoardAttachment(
	val blobId: String,
	val filename: String,
	val mime: String,
	val size: Long,
)

@Serializable
data class TaskBoardVersion(
	val epoch: Long,
	val version: Long,
)

@Serializable
data class CrossDomainPresenceVersion(
	val epoch: Long,
	val version: Long,
)

@Serializable
data class CrossDomainPresenceSession(
	val team: String,
	val gatewayId: String,
	val status: String,
	val kind: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val sessionLabel: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val description: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lastActive: Long? = null,
	val queueDepth: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val working: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val needsLogin: Boolean? = null,
)

@Serializable
data class SessionPrompt(
	val id: String,
	val title: String,
	val body: List<String>,
)

@Serializable
data class BlobRange(
	val offset: Long,
	val length: Long,
)

@Serializable
data class CrossDomainShareEntry(
	val sessionTarget: String,
	val target: CrossDomainShareTarget,
)

@Serializable
data class DeviceReading(
	val spec: AssistantFieldSpec,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val value: JsonElement? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val low: DeviceExtreme? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val high: DeviceExtreme? = null,
)

@Serializable
data class DeviceExtreme(
	val value: Double,
	val at: Long,
)

@Serializable
data class DeviceSensorPayload(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val name: String? = null,
	val data: JsonObject,
	val services: List<String>,
	val at: Long,
	val radio: String,
)

@Serializable
data class DeviceLastAlarm(
	val type: String,
	val at: Long,
)

@Serializable
data class DeviceNearby(
	val mac: String,
	val radio: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val name: String? = null,
	val signal: Long,
	val data: JsonObject,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val services: List<String>? = null,
)

@Serializable
data class McpConnectionRow(
	val id: String,
	val revision: Long,
	val connection: McpConnection,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val entryId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val toolCount: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val failure: McpFailure? = null,
)

@Serializable
data class McpFailure(
	val code: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val status: Long? = null,
)

@Serializable
data class McpWatchRow(
	val id: String,
	val revision: Long,
	val watch: McpWatch,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val at: Long? = null,
	val stale: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val failure: McpFailure? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val failingSince: Long? = null,
	val users: List<String>,
)

@Serializable
data class McpTool(
	val name: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val title: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val description: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val inputSchema: JsonElement? = null,
	val readOnly: Boolean,
	val destructive: Boolean,
)

@Serializable
data class RadioLastRepair(
	val at: Long,
	val event: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val by: String? = null,
	val silentMs: Long,
	val outcome: String,
)

@Serializable
data class ConsoleDescription(
	val builtins: List<ConsoleBuiltinDescription>,
	val entities: List<ConsoleEntityDescription>,
)

@Serializable
data class ConsoleBuiltinDescription(
	val name: String,
	val receiver: String,
	val params: List<ConsoleBuiltinParam>,
	val returns: String,
	val description: String,
)

@Serializable
data class ConsoleBuiltinParam(
	val name: String,
	val type: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val optional: Boolean? = null,
)

@Serializable
data class ConsoleEntityDescription(
	val name: String,
	val description: String,
	val catalogue: Boolean,
	val members: List<ConsoleMemberDescription>,
)

@Serializable
data class ConsoleMemberDescription(
	val name: String,
	val kind: String,
	val returns: String,
	val description: String,
	val params: List<ConsoleParamDescription>,
	val slow: Boolean,
)

@Serializable
data class ConsoleParamDescription(
	val name: String,
	val type: String,
	val description: String,
	val optional: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val completes: String? = null,
)

@Serializable
data class ConsoleDeviceIds(
	val id: String,
	val name: String,
	val readings: List<String>,
)

@Serializable
data class ConsoleLabelledId(
	val id: String,
	val label: String,
)

@Serializable
data class ConsoleConnectionIds(
	val id: String,
	val name: String,
	val tools: List<ConsoleToolIds>,
)

@Serializable
data class ConsoleToolIds(
	val name: String,
	val readOnly: Boolean,
	val destructive: Boolean,
	val args: List<String>,
)

@Serializable
data class ConsoleResultItem(
	val value: JsonElement,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val type: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val entity: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val assigned: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val cut: ConsoleCut? = null,
)

@Serializable
data class ConsoleCut(
	val shown: Long,
	val total: Long,
)

@Serializable
data class ConsoleIssue(
	val code: String,
	val start: Long,
	val end: Long,
	val message: String,
)

@Serializable
data class AssistantWatcherBackoff(
	val until: Long,
	val reason: String,
)

@Serializable
data class AssistantActionDescriptor(
	val key: String,
	val label: String,
	val description: String,
)

@Serializable
data class AssistantIntegration(
	val id: String,
	val label: String,
	val grants: List<String>,
)

@Serializable
data class AutomationLastRun(
	val at: Long,
	val revision: Long,
	val steps: List<AutomationLastStep>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val active: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val inFlight: List<String>? = null,
	val running: Boolean,
)

@Serializable
data class AutomationLastStep(
	val path: String,
	val kind: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val outcome: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val reason: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val side: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val case: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val passes: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val value: ShownValue? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val function: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val startMs: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val endMs: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val retrying: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val retriedMs: Long? = null,
)

@Serializable
data class ShownValue(
	val shown: String,
	val type: String,
)

@Serializable
data class AutomationServes(
	val triggers: List<AutomationTriggerOffer>,
	val actions: List<AutomationActionOffer>,
	val numbers: List<AutomationNumberOffer>,
	val devices: List<AutomationDeviceOffer>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val functions: AutomationFunctionServes? = null,
	val conditions: AutomationConditionServes,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val gate: AutomationGateServes? = null,
)

@Serializable
data class AutomationTriggerOffer(
	val kind: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val variables: List<AutomationTriggerVariable>? = null,
)

@Serializable
data class AutomationTriggerVariable(
	val name: String,
	val description: String,
)

@Serializable
data class AutomationActionOffer(
	val kind: String,
	val label: String,
	val confirm: Boolean,
	val home: Boolean,
	val params: List<AutomationActionParam>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val gives: String? = null,
)

@Serializable
data class AutomationActionParam(
	val name: String,
	val label: String,
	val kind: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val max: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val lines: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val optional: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val options: List<AutomationActionOption>? = null,
)

@Serializable
data class AutomationActionOption(
	val value: String,
	val label: String,
)

@Serializable
data class AutomationNumberOffer(
	val device: String,
	val measure: String,
	val label: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val unit: String? = null,
	val decimals: Long,
)

@Serializable
data class AutomationDeviceOffer(
	val device: String,
	val name: String,
)

@Serializable
data class AutomationFunctionServes(
	val max: Long,
	val steps: List<String>,
	val paramTypes: List<String>,
	val statements: List<AutomationStatementOffer>,
	val unnamed: Boolean,
	val script: Boolean,
)

@Serializable
data class AutomationStatementOffer(
	val kind: String,
	val label: String,
)

@Serializable
data class AutomationConditionServes(
	val operators: List<String>,
	val values: Long,
)

@Serializable
data class AutomationGateServes(
	val hold: Boolean,
	val quiet: Boolean,
)

@Serializable
data class AutomationPlaceholderSpan(
	val action: Long,
	val param: String,
	val start: Long,
	val end: Long,
)

@Serializable
data class AutomationPreviewMatch(
	val title: String,
	val at: Long,
)

@Serializable
data class AutomationPreviewVariable(
	val name: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val shown: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val type: String? = null,
)

@Serializable
data class AutomationPreviewPlaceholder(
	val start: Long,
	val end: Long,
	val message: String,
)

@Serializable
data class AutomationExpressionPreview(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val shown: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val type: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val mismatch: Boolean? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val issue: AutomationExpressionIssue? = null,
)

@Serializable
data class AutomationExpressionIssue(
	val start: Long,
	val end: Long,
	val message: String,
)

@Serializable
data class AutomationPreviewCondition(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val warning: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val issue: AutomationConditionIssue? = null,
)

@Serializable
data class AutomationConditionIssue(
	val start: Long,
	val end: Long,
	val message: String,
)

@Serializable
data class AutomationIssue(
	val level: String,
	val record: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val id: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val step: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val param: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val start: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val end: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val case: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val value: String? = null,
	val line: String,
)

@Serializable
data class ScriptVariable(
	val name: String,
	val type: String,
	val start: Long,
	val end: Long,
)

@Serializable
data class ScriptType(
	val name: String,
	val members: List<ScriptTypeMember>,
)

@Serializable
data class ScriptTypeMember(
	val name: String,
	val type: String,
)

@Serializable
data class ScriptStatement(
	val step: String,
	val start: Long,
	val end: Long,
)

@Serializable
data class ScriptIssue(
	val start: Long,
	val end: Long,
	val message: String,
	val level: String,
)

@Serializable
data class ScriptSpan(
	val start: Long,
	val end: Long,
)

@Serializable
data class AssistantHomeCarriedIntegration(
	val id: String,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val grant: String? = null,
)

@Serializable
data class PendingTenantRef(
	val domainId: String,
	val nonce: String,
)

@Serializable
data class EnrollHandshakeRef(
	val adminOwnerSignPub: String,
	val adminOwnerBoxPub: String,
	val adminDomainId: String,
	val handshakeId: String,
	val pin: String,
)

@Serializable
data class SttsProvider(
	val id: String,
	val label: String,
	val path: String,
	val hasSample: Boolean,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val container: String? = null,
	val request: JsonObject,
	val defaults: SttsDefaults,
	val voices: List<SttsVoice>,
	val voiceHint: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val note: String? = null,
)

@Serializable
data class SttsDefaults(
	val voice: String,
)

@Serializable
data class SttsVoice(
	val id: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val label: String? = null,
)

@Serializable
data class SignedXDomainLinkEdge(
	val edge: XDomainLinkEdge,
	val ownerSignPub: String,
	val signature: String,
)

@Serializable
data class XDomainLinkEdge(
	val srcDomainId: String,
	val dstDomainId: String,
	val issuedAt: Long,
	val nonce: String,
)

@Serializable
data class SignedXDomainLinkRevocation(
	val revocation: XDomainLinkRevocation,
	val ownerSignPub: String,
	val signature: String,
)

@Serializable
data class XDomainLinkRevocation(
	val srcDomainId: String,
	val dstDomainId: String,
	val revokedAt: Long,
	val nonce: String,
)

@Serializable
data class SignedProvisionTenant(
	val provision: ProvisionTenant,
	val adminSignPub: String,
	val signature: String,
)

@Serializable
data class ProvisionTenant(
	val domainId: String,
	val displayName: String,
	val issuedAt: Long,
	val nonce: String,
)

@Serializable
data class SignedRemoveTenant(
	val removal: RemoveTenant,
	val adminSignPub: String,
	val signature: String,
)

@Serializable
data class RemoveTenant(
	val domainId: String,
	val issuedAt: Long,
	val nonce: String,
)

@Serializable
data class SignedSetDisplayName(
	val rename: SetDisplayName,
	val ownerSignPub: String,
	val signature: String,
)

@Serializable
data class SetDisplayName(
	val domainId: String,
	val displayName: String,
	val issuedAt: Long,
	val nonce: String,
)

@Serializable
data class SignedDeleteDomain(
	val deletion: DeleteDomain,
	val ownerSignPub: String,
	val signature: String,
)

@Serializable
data class DeleteDomain(
	val domainId: String,
	val issuedAt: Long,
	val nonce: String,
)

@Serializable
data class EnrollReveal(
	val ownerSignPub: String,
	val ownerBoxPub: String,
	val domainId: String,
	val salt: String,
)

@Serializable
data class SealedEnvelope(
	val ephemeralPub: String,
	val nonce: String,
	val ciphertext: String,
	val signature: String,
)

@Serializable
data class ConsoleApprovalJoin(
	val newSignPub: String,
	val newBoxPub: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val joinSig: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val device: String? = null,
)

@Serializable
data class XDomainUntrust(
	val myOwnerSignPub: String,
	val peerOwnerSignPub: String,
	val revokedAt: Long,
	val nonce: String,
)

@Serializable
data class RosterMember(
	val ownerSignPub: String,
	val displayName: String,
	val online: Boolean,
)

@Serializable
data class TrustPendingEntry(
	val initiatorOwnerSignPub: String,
	val rendezvousId: String,
)

@Serializable
data class PresencePlane(
	val epoch: Long,
	val version: Long,
)

@Serializable
data class OwnerFacts(
	val domainId: String,
	@EncodeDefault(EncodeDefault.Mode.ALWAYS)
	val displayName: String? = null,
	val isAdminDomain: Boolean,
)

@Serializable
data class DiscoverCoverage(
	val rosterKnown: Boolean,
	val asked: Long,
	val answered: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val unreachable: List<String>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val unreachablePeers: List<String>? = null,
)

@Serializable
data class GatewaySpawnPoints(
	val domainId: String,
	val gatewayId: String,
	val hostSpawns: List<String>,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val harnessSpawns: HarnessSpawns? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val claudeSpawns: List<String>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val copilotSpawns: List<String>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val containers: List<ContainerState>? = null,
)

@Serializable
data class HarnessSpawns(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val claude: List<String>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val opencode: List<String>? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val copilot: List<String>? = null,
)

@Serializable
data class ContainerState(
	val project: String,
	val state: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val failure: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val clis: List<String>? = null,
)

@Serializable
data class BoardEntryClear(
	val id: String,
	val state: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val parent: String? = null,
	val rank: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val session: BoardSession? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val trashedAt: Long? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val attachments: List<BoardStateAttachment>? = null,
	val version: Long,
)

@Serializable
data class BoardStateAttachment(
	val blobId: String,
	val size: Long,
	val mime: String,
)

@Serializable
data class BoardEntrySealed(
	val title: ContentEnvelope,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val body: ContentEnvelope? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val names: JsonObject? = null,
)

@Serializable
data class BoardCascaded(
	val id: String,
	val from: String,
	val to: String,
	val reason: String,
)

@Serializable
data class VaultEntryClear(
	val id: String,
	val revision: Long,
	val tombstone: Boolean,
	val changedAt: Long,
	val createdBy: String,
	val createdAt: Long,
	val updatedAt: Long,
)

@Serializable
data class VaultEntrySealed(
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val publicTitle: ContentEnvelope? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val publicDescription: ContentEnvelope? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val privateTitle: ContentEnvelope? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val privateDescription: ContentEnvelope? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val value: ContentEnvelope? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val gateways: ContentEnvelope? = null,
)

@Serializable
data class PolicyRef(
	val policyId: String,
	val policyRevision: Long,
)

@Serializable
data class VaultTypedWhy(
	val code: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val policyId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val policyName: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val entryId: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val unusable: String? = null,
)

@Serializable
data class VaultAnswering(
	val entryId: String,
	val policy: PolicyRef,
)

@Serializable
data class VaultAnswerRefusal(
	val code: String,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val unusable: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val policy: String? = null,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val max: Long? = null,
)

@Serializable
data class RoutineAttention(
	val occurrenceId: String,
	val scheduledAt: Long,
	val entryIds: List<String>,
)

@Serializable
data class ScheduledTarget(
	val domainId: String,
	val gatewayId: String,
	val sessionId: String,
)

@Serializable
data class ScheduledSender(
	val conversationId: String,
	val device: String,
)

@Serializable
data class EnabledPlugin(
	/** The plugin's globally unique id, as its manifest declares it. */
	val id: String,
	/** Agent-facing usage guidance for this capability, surfaced to the session. */
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val instructions: String? = null,
)

@Serializable
data class WorkspaceKnowledgeNote(
	val text: String,
	val revision: Long,
	val sourceChanged: Boolean,
	val changedRefs: Long,
	val brokenRefs: Long,
)

@Serializable
data class WorkspaceKnowledgeFacts(
	val members: Long,
	val references: Long,
	val fanIn: Long,
	val fanOut: Long,
	val supertypes: Long,
	val subtypes: Long,
	val comments: Long,
	@EncodeDefault(EncodeDefault.Mode.NEVER)
	val counts: WorkspaceKnowledgeCounts? = null,
)

data class FieldTypeRow(val kind: String, val label: String, val operators: List<String>)

/** shown = stored * scale + offset. */
data class UnitDisplay(val unit: String, val display: String, val scale: Double, val offset: Double)

object FieldTypes {
	val ROWS: Map<String, FieldTypeRow> = mapOf(
		"enumeration" to FieldTypeRow("enumeration", "Choice", listOf("is", "is_not")),
		"text" to FieldTypeRow("text", "Text", listOf("is", "is_not", "contains", "contains_not")),
		"number" to FieldTypeRow("number", "Number", listOf()),
		"bytes" to FieldTypeRow("bytes", "Bytes", listOf()),
	)
	val OPERATOR_LABELS: Map<String, String> = mapOf("is" to "is", "is_not" to "is not", "contains" to "contains", "contains_not" to "does not contain")
	/** A condition holding several values. */
	val LIST_OPERATOR_LABELS: Map<String, String> = mapOf("is" to "is any of", "is_not" to "is none of", "contains" to "contains any of", "contains_not" to "contains none of")
	val UNIT_SUFFIXES: Map<String, String> = mapOf("C" to " °C", "F" to " °F", "%" to "%")
	val UNIT_DISPLAYS: List<UnitDisplay> = listOf(UnitDisplay("C", "F", 1.8, 32.0))
	const val CONVERTED_DECIMALS: Int = 2
	const val BYTES_PER_ROW: Int = 8
}

/** `of_field`: the watched field's own type. */
data class TriggerGive(val name: String, val type: String)

object TriggerGives {
	const val OF_FIELD: String = "of_field"
	/** Every event gives these beside its source's fields. */
	val EVENT_FIELDS: List<String> = listOf("id", "title", "url")
	val BY_TRIGGER: Map<String, List<TriggerGive>> = mapOf(
		"event" to listOf(TriggerGive("event", "event"), TriggerGive("source", "text")),
		"value" to listOf(TriggerGive("value", "of_field"), TriggerGive("field", "text")),
		"crossing" to listOf(TriggerGive("reading", "number"), TriggerGive("device", "text"), TriggerGive("measure", "text"), TriggerGive("threshold", "number")),
		"expression" to listOf(TriggerGive("value", "of_field"), TriggerGive("threshold", "number")),
		"time" to listOf(TriggerGive("time", "time")),
		"interval" to listOf(TriggerGive("time", "time")),
	)
}
