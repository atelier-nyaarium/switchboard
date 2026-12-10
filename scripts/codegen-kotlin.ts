import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { z } from "zod";
import { OWNER_OP_KIND_LIST } from "../src/federation-server/ownerOpRegistry.js";
import {
	AdmissionSchema,
	RevocationSchema,
	SignedAdmissionSchema,
	SignedRevocationSchema,
} from "../src/shared/admission.js";
import {
	AUTOMATION_TRIGGER_GIVES,
	EVENT_GIVEN_FIELDS,
	GIVEN_TYPES,
	GIVES_OF_FIELD,
} from "../src/shared/automation-fit.js";
import { FUNCTION_STATEMENT_KINDS, RUN_FRAMES_MAX, WALK_ENTRIES_MAX } from "../src/shared/automation-walk.js";
import { CHANNEL_FILES_MAX } from "../src/shared/channel-file.js";
import {
	CONSOLE_ANSWER_WAIT_MS,
	CONSOLE_PROTOCOL_VERSION,
	CREATE_SESSION_BOUND_MS,
} from "../src/shared/console-protocol.js";
import { SHIPPED_DEFINITIONS } from "../src/shared/device-definitions/index.js";
import {
	ConsoleApprovalOpSchema,
	ConsoleApprovalResultSchema,
	EnrollHandshakeOpSchema,
	EnrollHandshakeResultSchema,
	EnrollOpSchema,
	EnrollResultSchema,
	FirstRootSchema,
	PendingTenantSchema,
	RosterRequestSchema,
	RosterResultSchema,
	SignedFirstRootSchema,
	TransportRequestSchema,
	TransportResultSchema,
	TrustHandshakeOpSchema,
	TrustHandshakeResultSchema,
	TrustPendingRequestSchema,
	TrustPendingResultSchema,
} from "../src/shared/federation-lifecycle.js";
import { SignedXDomainUntrustSchema } from "../src/shared/federation-protocol.js";
import {
	BYTES_PER_ROW,
	CONVERTED_DECIMALS,
	FIELD_KINDS,
	FIELD_TYPES,
	type FieldTypeRow,
	LIST_OPERATOR_LABELS,
	OPERATOR_LABELS,
	RULE_OPERATORS,
	UNIT_DISPLAYS,
	UNITS,
} from "../src/shared/field-types.js";
import { unescapedBrace } from "../src/shared/icu-pattern.js";
import { CONSOLE_STRING_NEST_MAX } from "../src/shared/live-console-grammar.js";
import {
	BLOB_CHUNK_BYTES,
	FEDERATION_PROTOCOL_FLOOR,
	FEDERATION_PROTOCOL_VERSION,
	MAX_BLOB_BYTES,
} from "../src/shared/router-protocol.js";
import {
	BlobBeginAnswerSchema,
	BlobBeginValueSchema,
	BlobChunkAnswerSchema,
	BlobChunkValueSchema,
	BlobFetchAnswerSchema,
	BlobFetchValueSchema,
	BlobLeaseSchema,
	BlobUploadStatusAnswerSchema,
	BlobUploadStatusValueSchema,
	BOARD_ATTACHMENTS_MAX,
	BOARD_AUTO_DOWNLOAD_MAX_BYTES,
	ChannelFileSchema,
	ConsoleCloseSessionResultSchema,
	ConsoleContainerResultSchema,
	ConsoleCreateSessionResultSchema,
	ConsoleForgetResultSchema,
	ConsoleListDirsResultSchema,
	ConsoleOpSchema,
	ConsolePeekResultSchema,
	ConsolePollResultSchema,
	ConsoleReloadPluginsResultSchema,
	ConsoleRenameSessionResultSchema,
	ConsoleReportReadResultSchema,
	ConsoleRespondResultSchema,
	ConsoleSendResultSchema,
	ConsoleSessionPromptAnswerResultSchema,
	ConsoleSessionPromptResultSchema,
	ConsoleTmuxSendResultSchema,
	ContentEnvelopeSchema,
	CrossDomainCancelResultSchema,
	CrossDomainConfirmResultSchema,
	CrossDomainListenResultSchema,
	CrossDomainListenStateResultSchema,
	CrossDomainListPeersResultSchema,
	CrossDomainListSharesResultSchema,
	CrossDomainPresenceEntrySchema,
	CrossDomainRequestResultSchema,
	CrossDomainShareResultSchema,
	CrossDomainShareTargetSchema,
	CrossDomainUnlinkResultSchema,
	CrossDomainUnshareResultSchema,
	GatewayBootstrapBundleSchema,
	GatewayBootstrapFrameSchema,
	GatewayBootstrapPutResultSchema,
	GatewayBootstrapPutValueSchema,
	GatewayBootstrapStatusResultSchema,
	GatewayBootstrapStatusValueSchema,
	GatewayTransportSchema,
	GatewayValueOpSchema,
	HarnessSpawnsSchema,
	InboxRowSchema,
	KeyEnvelopeSchema,
	KeyGrantOpSchema,
	KeyGrantSchema,
	KeyReceiptEntrySchema,
	KeyReceiptOpSchema,
	KeyReceiptSchema,
	KeyReceiptsReadOpSchema,
	KeyReceiptsReadResultSchema,
	KeyRequestOpSchema,
	KeyRequestSchema,
	MailboxEntrySchema,
	OpKeySchema,
	OpResultEnvelopeSchema,
	OwnerOpSchema,
	PlaneLineageSchema,
	PlaneReadSchema,
	PlanesReadResultSchema,
	PlanesReadValueSchema,
	ProvisioningSchema,
	RowEnvelopeSchema,
	RowOriginSchema,
	TeamInfoSchema,
} from "../src/shared/schemas.js";
import { AssistantSourceSchema, ConsoleAssistantStateResultSchema } from "../src/shared/schemasAssistant.js";
import {
	ASSISTANT_HOME_SEALED_MAX_BYTES,
	AssistantHomeCarriedSchema,
	AssistantHomeCarriedWatcherSchema,
	AssistantHomePutResultSchema,
	AssistantHomePutValueSchema,
	AssistantHomeReadResultSchema,
	AssistantHomeReadValueSchema,
	AssistantHomeRecordSchema,
	AssistantHomeRefusalSchema,
	AssistantHomeReportSchema,
	AssistantHomeSealedSchema,
} from "../src/shared/schemasAssistantHome.js";
import { ACTION_OUTCOMES } from "../src/shared/schemasAssistantRecord.js";
import {
	AssistantFieldOptionSchema,
	AssistantFieldSpecSchema,
	AssistantRuleConditionSchema,
} from "../src/shared/schemasAssistantRules.js";
import {
	AssistantSendFileSchema,
	AssistantSendIntentSchema,
	AssistantSendRequestSchema,
	AssistantSendRetractSchema,
	ConsoleAssistantSendAnswerResultSchema,
} from "../src/shared/schemasAssistantSend.js";
import {
	ACTION_PARAM_KINDS,
	AUTOMATION_ACTIONS_MAX,
	AUTOMATION_COOL_DOWN_MAX_SEC,
	AUTOMATION_HOLD_MAX_SEC,
	AUTOMATION_INTERVAL_MAX_MIN,
	AUTOMATION_LABEL_MAX,
	AUTOMATION_RUN_REFUSALS,
	AutomationActionSchema,
	AutomationConditionSchema,
	AutomationFunctionRowSchema,
	AutomationRowSchema,
	AutomationSchema,
	AutomationTriggerSchema,
	CarriedAutomationSchema,
	CarriedFunctionSchema,
	ConsoleAutomationDeleteResultSchema,
	ConsoleAutomationListResultSchema,
	ConsoleAutomationPreviewResultSchema,
	ConsoleAutomationPutResultSchema,
	ConsoleAutomationRunResultSchema,
	CROSSING_DIRECTIONS,
	FunctionReadsSchema,
	RETRY_FOR_MIN_DEFAULT,
	RETRY_FOR_MIN_MAX,
	RETRY_FOR_MIN_MIN,
	RUN_OUTCOMES,
	TRIGGER_SOURCE_MAX,
} from "../src/shared/schemasAutomation.js";
import {
	AUTOMATION_ISSUE_LEVELS,
	AUTOMATION_SAVE_REFUSALS,
	AutomationSaveFunctionSchema,
	AutomationSaveRefusalSchema,
	ConsoleAutomationCheckResultSchema,
	ConsoleAutomationSaveResultSchema,
	ISSUE_LEVELS,
	SAVE_RECORDS,
} from "../src/shared/schemasAutomationSave.js";
import {
	BoardActorSchema,
	BoardObservationRowSchema,
	BoardOpSchema,
	BoardReadResultSchema,
	BoardStoredEntrySchema,
	BoardWriteResultSchema,
	BoardWriteSchema,
} from "../src/shared/schemasBoardState.js";
import {
	ConsoleAckFrameSchema,
	ConsoleHelloFrameSchema,
	ConsoleInboxRowsFrameSchema,
	ConsolePingFrameSchema,
	ConsolePlaneFrameSchema,
	ConsolePongFrameSchema,
	ConsoleRefusedFrameSchema,
	ConsoleSocketInboundSchema,
	ConsoleSocketOutboundSchema,
	ConsoleWelcomeFrameSchema,
} from "../src/shared/schemasConsoleSocket.js";
import {
	DEVICE_ACTIONS,
	DEVICE_CLOUD_STATES,
	DEVICE_CONSOLE_RESULTS,
	DEVICE_DRIVERS,
	DEVICE_EFFECTS,
	DEVICE_KINDS,
	DEVICE_MAX_RULES,
	DEVICE_RADIOS,
	DEVICE_REFUSAL_CODES,
	DEVICE_STATES,
	DEVICE_VERBS,
	DeviceAddressSchema,
	DeviceCandidateSchema,
	DeviceCloudStateSchema,
	DeviceDriverSchema,
	DeviceEffectSchema,
	DeviceIdSchema,
	DeviceKindSchema,
	DeviceLandedSchema,
	DeviceLiveStateSchema,
	DeviceNameSchema,
	DeviceRecordSchema,
	DeviceRefusalCodeSchema,
	DeviceRefusalSchema,
	DeviceRevisionSchema,
	DeviceScheduleActionSchema,
	DeviceScheduleRuleSchema,
	DeviceScheduleSchema,
	DeviceSettingPutSchema,
	DeviceSettingsSchema,
	DeviceStateSchema,
	DeviceVerbSchema,
	KASA_SETTING_KEYS,
	KasaClockSchema,
	KasaDeviceSettingsSchema,
	KasaSettingPutSchema,
} from "../src/shared/schemasDevices.js";
import {
	FUNCTION_NAME_MAX,
	FUNCTION_PARAM_TYPES,
	FUNCTION_PARAMS_MAX,
	FUNCTION_STEPS_MAX,
	FUNCTION_STEPS_TOTAL_MAX,
	FUNCTIONS_MAX,
	FunctionParamSchema,
	FunctionSchema,
	FunctionStepSchema,
	PARAM_NAME_MAX,
	PARAM_NAME_RE,
	RUN_VARIABLES_MAX,
	SCRIPT_SOURCE_MAX,
	STEP_ARGS_MAX,
	STEP_TEXT_MAX,
	StepArgSchema,
	SWITCH_CASE_VALUES_MAX,
	SWITCH_CASES_MAX,
	WAIT_MINUTES_MAX,
} from "../src/shared/schemasFunction.js";
import { RowRecipientSchema, RowStampSchema } from "../src/shared/schemasInbox.js";
import {
	ACT_TIERS,
	DEVICE_CAPABILITIES,
	INTEGRATION_DISCOVERIES,
	INTEGRATION_GROUPS,
	INTEGRATION_KEYS,
	INTEGRATION_NEED_KINDS,
	INTEGRATION_SETUP_KINDS,
	INTEGRATION_SETUP_PROTOCOLS,
	INTEGRATION_YIELDS,
	INTEGRATIONS,
	type IntegrationDeclaration,
	type IntegrationNeed,
} from "../src/shared/schemasIntegrations.js";
import {
	CONSOLE_COMPLETES,
	CONSOLE_INSTANT_CEILING,
	CONSOLE_INSTANT_FLOOR,
	CONSOLE_INSTANT_KEYS,
	CONSOLE_VALUE_BYTES,
	CONSOLE_VARIABLES_BYTES,
	CONSOLE_VARIABLES_MAX,
	ConsoleDescribeResultSchema,
	ConsoleEvalResultSchema,
	ConsoleIdsSchema,
} from "../src/shared/schemasLiveConsole.js";
import {
	MCP_ARGS_MAX_BYTES,
	MCP_CONSOLE_RESULTS,
	MCP_FAILURE_CODES,
	MCP_HEADER_RE,
	MCP_INTERVAL_MAX_MIN,
	MCP_NAME_MAX,
	MCP_REFUSALS,
	MCP_SCHEME_RE,
	MCP_URL_MAX,
} from "../src/shared/schemasMcp.js";
import {
	AssistantActRequestSchema,
	CapabilityGuardSchema,
	PHONE_CAPABILITIES,
	PHONE_CAPABILITY_KEYS,
	PHONE_CAPABILITY_WAIT_MS,
	PhoneCapabilityAnswerSchema,
	PhoneCapabilityRowSchema,
	PhoneContactSchema,
	PhonePermissionSchema,
	PhoneStatusKeySchema,
	UNAVAILABLE_REASONS,
	UnavailableReasonSchema,
} from "../src/shared/schemasPhoneCapabilities.js";
import {
	HoldClaimResultSchema,
	HoldClaimValueSchema,
	PHONE_HOLD_PLANE,
	PHONE_HOLD_WINDOW_MS,
	PhoneHoldPlaneSchema,
	PhoneHoldReadValueSchema,
	PhoneHoldRecordSchema,
} from "../src/shared/schemasPhoneHold.js";
import {
	AuthorizationPolicySchema,
	ConsolePolicyDeleteResultSchema,
	ConsolePolicyListResultSchema,
	ConsolePolicyPutResultSchema,
	MAX_POLICY_NAME_LEN,
	POLICY_REFUSAL_CODES,
	PolicyBindingSchema,
	PolicyRefusalSchema,
} from "../src/shared/schemasPolicy.js";
import { RADIO_CONSOLE_RESULTS } from "../src/shared/schemasRadio.js";
import {
	FriendPresenceProjectionSchema,
	OwnerPresenceProjectionSchema,
	RosterEntrySchema,
} from "../src/shared/schemasRouterPresence.js";
import {
	ConsoleRoutineDeleteResultSchema,
	ConsoleRoutineListResultSchema,
	ConsoleRoutineNextResultSchema,
	ConsoleRoutineOccurrenceResultSchema,
	ConsoleRoutinePutResultSchema,
	ConsoleRoutineRunResultSchema,
	RoutineMissSchema,
	RoutineSchema,
	RoutineStateSchema,
	RoutineTargetSchema,
} from "../src/shared/schemasRoutine.js";
import {
	ConsoleRunbookDeleteResultSchema,
	ConsoleRunbookFireResultSchema,
	ConsoleRunbookListResultSchema,
	ConsoleRunbookPreviewResultSchema,
	ConsoleRunbookPutResultSchema,
	RunbookFireTargetSchema,
	RunbookParameterSchema,
	RunbookSchema,
} from "../src/shared/schemasRunbook.js";
import {
	SCHEDULE_REFUSED_TOO_MANY_FILES,
	SCHEDULED_FAILURE_REASONS,
	ScheduleCancelValueSchema,
	ScheduledRecordSchema,
	ScheduledResultRowSchema,
	ScheduleSendValueSchema,
} from "../src/shared/schemasScheduled.js";
import { ConsoleScriptParseResultSchema, ConsoleScriptPrintResultSchema } from "../src/shared/schemasScript.js";
import {
	ConsoleSessionCutPlanResultSchema,
	ConsoleSessionCutStartResultSchema,
} from "../src/shared/schemasSessionCut.js";
import {
	CrossDomainShareValueSchema,
	CrossDomainUnlinkValueSchema,
	CrossDomainUnshareValueSchema,
} from "../src/shared/schemasShare.js";
import {
	CapabilitiesReportSchema,
	CapabilitySnapshotWireSchema,
	ReadAnchorsResultSchema,
	ReportReadSchema,
} from "../src/shared/schemasTier1.js";
import {
	ConsoleVaultAnswerEntryResultSchema,
	ConsoleVaultAnswerResultSchema,
	ConsoleVaultGrantsResultSchema,
	ConsoleVaultRevokeResultSchema,
	VAULT_ANSWER_REFUSAL_CODES,
	VAULT_TYPED_WHY_CODES,
	VAULT_UNUSABLE_CODES,
	VaultDeleteValueSchema,
	VaultGrantSchema,
	VaultHolderSchema,
	VaultListResultSchema,
	VaultListValueSchema,
	VaultPutSchema,
	VaultPutValueSchema,
	VaultRequestSchema,
	VaultRetractSchema,
	VaultStoredEntrySchema,
	VaultWriteResultSchema,
} from "../src/shared/schemasVault.js";
import {
	WireFixtureEntrySchema,
	WireFixtureSchema,
	WireFrameSchema,
	WireManifestSchema,
	WirePhoneDecodeSchema,
	WireRequestSchema,
	WireSealedSchema,
} from "../src/shared/schemasWireFixture.js";
import {
	FacetAnswerSchema,
	FacetCommentSchema,
	FacetSymbolSchema,
	FacetTargetSchema,
	FacetTypeSchema,
	FacetUnboundTypeSchema,
	FacetUseSchema,
	FileDestinationSchema,
	FileHistoryAnswerSchema,
	FileMutationAnswerSchema,
	FileMutationSchema,
	FileStateAnswerSchema,
	HistoryCommitSchema,
	KnowledgeAnswerSchema,
	KnowledgeCountsSchema,
	MAX_HISTORY_COMMITS,
	OutlineAnswerSchema,
	OutlineSymbolSchema,
	PaintTextAnswerSchema,
	ReadAnswerSchema,
	SaveIssueSchema,
	SaveSpanAnswerSchema,
	SymbolFacetAnswerSchema,
	SymbolFacetSchema,
	SymbolSourceAnswerSchema,
	TooLargeAnswerSchema,
	TreeAnswerSchema,
	TreeEntrySchema,
} from "../src/shared/schemasWorkspace.js";
import { SCRIPT_RESERVED } from "../src/shared/script-grammar.js";
import { HARNESS, SESSION_HARNESSES, UNNAMED_HARNESS, UNPICKED_WORD } from "../src/shared/session-harness.js";
import {
	ADDRESS_SEP,
	CONV_TAG,
	DEFAULT_SESSION,
	MAX_CONV_ID_LEN,
	MAX_SLUG_LEN,
	NOTICE_TAG,
	SLUG_RE,
} from "../src/shared/session-id.js";
import { SttsProvidersSchema } from "../src/shared/stts-providers.js";
import {
	ASSISTANT_ROLE,
	ASSISTANT_RULE_CONDITIONS_MAX,
	ASSISTANT_RULE_VALUE_MAX,
	BEARER_PREFIX,
	BOARD_OUTCOME_APPLIED,
	CONDITION_VALUES_MAX,
	CONSOLE_REASON_CURSOR_STALE,
	CONSOLE_TOKEN_HEADER,
	CONTENT_NONCE_BYTES,
	GATEWAY_ERROR_INBOX_UNAVAILABLE,
	GATEWAY_ERROR_NOT_ADMITTED,
	GATEWAY_ERROR_NOT_REGISTERED,
	GATEWAY_ERROR_STALE_INCARNATION,
	GATEWAY_REASON_NO_WAITER,
	OP_OUTCOME_ACCEPTED,
	OP_OUTCOME_REFUSED,
	OP_REASON_CLOCK_SKEW,
	OP_REASON_NOT_ADMITTED,
	OP_REASON_NOT_SERVED,
	ROUTER_PATHS,
	ROUTINE_FORGET_DAYS_DEFAULT,
	ROUTINE_FORGET_DAYS_MAX,
	ROUTINE_FORGET_DAYS_MIN,
	SIGNING_TAGS,
	WIRE_NONCE_BYTES,
} from "../src/shared/wire-vocabulary.js";

const OUT_PATH =
	process.env.KOTLIN_PROTOCOL_OUT ??
	join(import.meta.dir, "../android/app/src/main/java/com/atelier_nyaarium/switchboard/proto/Protocol.kt");
const PHONE_CAPABILITY_REGISTRY_OUT_PATH =
	process.env.KOTLIN_PHONE_CAPABILITY_REGISTRY_OUT ??
	join(
		import.meta.dir,
		"../android/app/src/main/java/com/atelier_nyaarium/switchboard/proto/PhoneCapabilityRegistry.kt",
	);
const INTEGRATION_REGISTRY_OUT_PATH =
	process.env.KOTLIN_INTEGRATION_REGISTRY_OUT ??
	join(import.meta.dir, "../android/app/src/main/java/com/atelier_nyaarium/switchboard/proto/IntegrationRegistry.kt");
const HARNESS_REGISTRY_OUT_PATH =
	process.env.KOTLIN_HARNESS_REGISTRY_OUT ??
	join(import.meta.dir, "../android/app/src/main/java/com/atelier_nyaarium/switchboard/proto/HarnessRegistry.kt");
const DEVICE_DEFINITIONS_OUT_PATH =
	process.env.KOTLIN_DEVICE_DEFINITIONS_OUT ??
	join(import.meta.dir, "../android/app/src/main/java/com/atelier_nyaarium/switchboard/proto/DeviceDefinitions.kt");

const ROOTS: z.ZodType[] = [
	RowRecipientSchema,
	RowStampSchema,
	PhoneHoldRecordSchema,
	PhoneHoldPlaneSchema,
	HoldClaimValueSchema,
	HoldClaimResultSchema,
	PhoneHoldReadValueSchema,
	PhonePermissionSchema,
	UnavailableReasonSchema,
	CapabilityGuardSchema,
	PhoneStatusKeySchema,
	PhoneContactSchema,
	...PHONE_CAPABILITY_KEYS.flatMap((key) => [PHONE_CAPABILITIES[key].request, PHONE_CAPABILITIES[key].answer]),
	PhoneCapabilityRowSchema,
	PhoneCapabilityAnswerSchema,
	AssistantActRequestSchema,
	ChannelFileSchema,
	TeamInfoSchema,
	MailboxEntrySchema,
	CrossDomainShareTargetSchema,
	ConsoleOpSchema,
	ConsolePollResultSchema,
	FirstRootSchema,
	SignedFirstRootSchema,
	CrossDomainPresenceEntrySchema,
	ConsoleSendResultSchema,
	ConsoleRespondResultSchema,
	ConsoleHelloFrameSchema,
	ConsoleAckFrameSchema,
	ConsolePingFrameSchema,
	ConsoleSocketInboundSchema,
	ConsoleWelcomeFrameSchema,
	ConsoleInboxRowsFrameSchema,
	ConsolePlaneFrameSchema,
	ConsoleRefusedFrameSchema,
	ConsolePongFrameSchema,
	ConsoleSocketOutboundSchema,
	ConsolePeekResultSchema,
	ConsoleTmuxSendResultSchema,
	ConsoleCreateSessionResultSchema,
	ConsoleReloadPluginsResultSchema,
	ConsoleContainerResultSchema,
	ConsoleSessionPromptResultSchema,
	ConsoleSessionPromptAnswerResultSchema,
	ConsoleForgetResultSchema,
	ConsoleReportReadResultSchema,
	ConsoleCloseSessionResultSchema,
	ConsoleRenameSessionResultSchema,
	ConsoleListDirsResultSchema,
	BlobLeaseSchema,
	BlobBeginValueSchema,
	BlobChunkValueSchema,
	BlobUploadStatusValueSchema,
	BlobFetchValueSchema,
	BlobBeginAnswerSchema,
	BlobChunkAnswerSchema,
	BlobUploadStatusAnswerSchema,
	BlobFetchAnswerSchema,
	CrossDomainListenResultSchema,
	CrossDomainRequestResultSchema,
	CrossDomainConfirmResultSchema,
	CrossDomainCancelResultSchema,
	CrossDomainListenStateResultSchema,
	CrossDomainShareResultSchema,
	CrossDomainUnshareResultSchema,
	CrossDomainListSharesResultSchema,
	CrossDomainListPeersResultSchema,
	CrossDomainUnlinkResultSchema,
	PolicyBindingSchema,
	AuthorizationPolicySchema,
	PolicyRefusalSchema,
	ConsolePolicyListResultSchema,
	ConsolePolicyPutResultSchema,
	ConsolePolicyDeleteResultSchema,
	ConsoleSessionCutPlanResultSchema,
	ConsoleSessionCutStartResultSchema,
	DeviceKindSchema,
	DeviceDriverSchema,
	DeviceCloudStateSchema,
	DeviceIdSchema,
	DeviceNameSchema,
	DeviceAddressSchema,
	DeviceRevisionSchema,
	DeviceRecordSchema,
	DeviceStateSchema,
	DeviceScheduleActionSchema,
	DeviceVerbSchema,
	DeviceLiveStateSchema,
	DeviceScheduleRuleSchema,
	DeviceScheduleSchema,
	KasaClockSchema,
	KasaDeviceSettingsSchema,
	DeviceSettingsSchema,
	KasaSettingPutSchema,
	DeviceSettingPutSchema,
	DeviceCandidateSchema,
	DeviceRefusalCodeSchema,
	DeviceEffectSchema,
	DeviceLandedSchema,
	DeviceRefusalSchema,
	...Object.values(DEVICE_CONSOLE_RESULTS),
	...Object.values(MCP_CONSOLE_RESULTS),
	...Object.values(RADIO_CONSOLE_RESULTS),
	ConsoleDescribeResultSchema,
	ConsoleIdsSchema,
	ConsoleEvalResultSchema,
	AssistantSourceSchema,
	ConsoleAssistantStateResultSchema,
	AutomationConditionSchema,
	AutomationTriggerSchema,
	AutomationActionSchema,
	AutomationSchema,
	FunctionParamSchema,
	StepArgSchema,
	FunctionStepSchema,
	FunctionSchema,
	CarriedAutomationSchema,
	CarriedFunctionSchema,
	AutomationRowSchema,
	FunctionReadsSchema,
	AutomationFunctionRowSchema,
	ConsoleAutomationListResultSchema,
	ConsoleAutomationPutResultSchema,
	ConsoleAutomationDeleteResultSchema,
	ConsoleAutomationPreviewResultSchema,
	ConsoleAutomationRunResultSchema,
	AutomationSaveFunctionSchema,
	AutomationSaveRefusalSchema,
	ConsoleAutomationSaveResultSchema,
	ConsoleAutomationCheckResultSchema,
	ConsoleScriptPrintResultSchema,
	ConsoleScriptParseResultSchema,
	AssistantHomeCarriedWatcherSchema,
	AssistantHomeCarriedSchema,
	AssistantHomeSealedSchema,
	AssistantHomeRecordSchema,
	AssistantHomeReportSchema,
	AssistantHomeReadValueSchema,
	AssistantHomeReadResultSchema,
	AssistantHomePutValueSchema,
	AssistantHomeRefusalSchema,
	AssistantHomePutResultSchema,
	AssistantRuleConditionSchema,
	AssistantFieldOptionSchema,
	AssistantFieldSpecSchema,
	AssistantSendFileSchema,
	AssistantSendIntentSchema,
	AssistantSendRequestSchema,
	AssistantSendRetractSchema,
	ConsoleAssistantSendAnswerResultSchema,
	ProvisioningSchema,
	SttsProvidersSchema,
	AdmissionSchema,
	SignedAdmissionSchema,
	RevocationSchema,
	SignedRevocationSchema,
	EnrollOpSchema,
	EnrollResultSchema,
	EnrollHandshakeOpSchema,
	EnrollHandshakeResultSchema,
	ConsoleApprovalOpSchema,
	ConsoleApprovalResultSchema,
	PendingTenantSchema,
	GatewayTransportSchema,
	GatewayBootstrapBundleSchema,
	GatewayBootstrapFrameSchema,
	GatewayBootstrapPutValueSchema,
	GatewayBootstrapPutResultSchema,
	GatewayBootstrapStatusValueSchema,
	GatewayBootstrapStatusResultSchema,
	ContentEnvelopeSchema,
	KeyEnvelopeSchema,
	KeyRequestSchema,
	KeyGrantSchema,
	KeyReceiptSchema,
	KeyRequestOpSchema,
	KeyGrantOpSchema,
	KeyReceiptOpSchema,
	KeyReceiptsReadOpSchema,
	KeyReceiptEntrySchema,
	KeyReceiptsReadResultSchema,
	SignedXDomainUntrustSchema,
	RosterRequestSchema,
	RosterResultSchema,
	TrustHandshakeOpSchema,
	TrustHandshakeResultSchema,
	TrustPendingRequestSchema,
	TrustPendingResultSchema,
	TransportRequestSchema,
	TransportResultSchema,
	OwnerOpSchema,
	GatewayValueOpSchema,
	PlaneLineageSchema,
	PlaneReadSchema,
	PlanesReadResultSchema,
	PlanesReadValueSchema,
	InboxRowSchema,
	RowEnvelopeSchema,
	RowOriginSchema,
	OpKeySchema,
	OpResultEnvelopeSchema,
	OwnerPresenceProjectionSchema,
	FriendPresenceProjectionSchema,
	RosterEntrySchema,
	CrossDomainShareValueSchema,
	CrossDomainUnshareValueSchema,
	CrossDomainUnlinkValueSchema,
	BoardStoredEntrySchema,
	BoardActorSchema,
	BoardOpSchema,
	BoardWriteSchema,
	BoardWriteResultSchema,
	BoardReadResultSchema,
	BoardObservationRowSchema,
	VaultStoredEntrySchema,
	VaultPutSchema,
	VaultWriteResultSchema,
	VaultListResultSchema,
	VaultListValueSchema,
	VaultPutValueSchema,
	VaultDeleteValueSchema,
	VaultRequestSchema,
	VaultRetractSchema,
	VaultGrantSchema,
	ConsoleVaultAnswerResultSchema,
	ConsoleVaultAnswerEntryResultSchema,
	ConsoleVaultGrantsResultSchema,
	ConsoleVaultRevokeResultSchema,
	RunbookParameterSchema,
	RunbookSchema,
	RunbookFireTargetSchema,
	ConsoleRunbookListResultSchema,
	ConsoleRunbookPutResultSchema,
	ConsoleRunbookDeleteResultSchema,
	ConsoleRunbookPreviewResultSchema,
	ConsoleRunbookFireResultSchema,
	RoutineTargetSchema,
	RoutineSchema,
	RoutineMissSchema,
	RoutineStateSchema,
	ConsoleRoutineListResultSchema,
	ConsoleRoutinePutResultSchema,
	ConsoleRoutineDeleteResultSchema,
	ConsoleRoutineNextResultSchema,
	ConsoleRoutineOccurrenceResultSchema,
	ConsoleRoutineRunResultSchema,
	ScheduledRecordSchema,
	ScheduleSendValueSchema,
	ScheduleCancelValueSchema,
	ScheduledResultRowSchema,
	CapabilitiesReportSchema,
	CapabilitySnapshotWireSchema,
	ReportReadSchema,
	ReadAnchorsResultSchema,
	WireFrameSchema,
	WireRequestSchema,
	WirePhoneDecodeSchema,
	WireSealedSchema,
	VaultHolderSchema,
	WireFixtureSchema,
	WireFixtureEntrySchema,
	WireManifestSchema,
	TreeEntrySchema,
	TreeAnswerSchema,
	ReadAnswerSchema,
	OutlineSymbolSchema,
	OutlineAnswerSchema,
	SymbolSourceAnswerSchema,
	KnowledgeAnswerSchema,
	SaveIssueSchema,
	SaveSpanAnswerSchema,
	FileDestinationSchema,
	FileMutationSchema,
	FileMutationAnswerSchema,
	FileStateAnswerSchema,
	KnowledgeCountsSchema,
	SymbolFacetSchema,
	FacetSymbolSchema,
	FacetUseSchema,
	FacetTargetSchema,
	FacetTypeSchema,
	FacetUnboundTypeSchema,
	FacetCommentSchema,
	HistoryCommitSchema,
	FacetAnswerSchema,
	SymbolFacetAnswerSchema,
	FileHistoryAnswerSchema,
	TooLargeAnswerSchema,
	PaintTextAnswerSchema,
];

type DecodePolicy = "strict" | "preserve";

const strict = (names: string[]): [string, DecodePolicy][] => names.map((name) => [name, "strict"]);

/** Preserve keeps an unknown kind; strict refuses it. */
const SEALED_ROOTS = new Map<string, DecodePolicy>([
	...strict([
		"ConsoleOp",
		"EnrollOp",
		"EnrollHandshakeOp",
		"ConsoleApprovalOp",
		"TrustHandshakeOp",
		"CrossDomainShareTarget",
		"RunbookFireTarget",
		"BoardOp",
		"BoardActor",
		"VaultGrant",
		"VaultHolder",
		"VaultRequest",
		"DeviceSettings",
		"DeviceSettingPut",
		"KasaSettingPut",
		...Object.values(DEVICE_CONSOLE_RESULTS).map(idOf),
		"WireFixture",
		"WorkspaceFileMutation",
		"WorkspaceFileDestination",
		"WorkspaceFacet",
		"WorkspaceFacetAnswer",
		"PhoneCapabilityAnswer",
		"ConsoleEvalResult",
	]),
	["AssistantFieldSpec", "preserve"],
	["AutomationTrigger", "preserve"],
	["AutomationAction", "preserve"],
	["StepArg", "strict"],
	["FunctionStep", "preserve"],
	["AutomationSaveFunction", "strict"],
	["ConsoleDeviceReadResult", "preserve"],
]);

/** Phone parses these manually. */
const MEMBER_ONLY_UNIONS = new Set(["ConsoleSocketInbound", "ConsoleSocketOutbound"]);

for (const schema of ROOTS) {
	const id = z.globalRegistry.get(schema)?.id;
	const def = (schema as unknown as { _zod: { def: { discriminator?: string } } })._zod.def;
	if (id && def.discriminator && !SEALED_ROOTS.has(id) && !MEMBER_ONLY_UNIONS.has(id)) {
		throw new Error(`classify ${id} in SEALED_ROOTS`);
	}
}
for (const name of SEALED_ROOTS.keys()) {
	if (!ROOTS.some((schema) => z.globalRegistry.get(schema)?.id === name)) throw new Error(`${name} is not in ROOTS`);
}
{
	const manifest = JSON.parse(
		readFileSync(join(import.meta.dir, "../tests/fixtures/protocol/_manifest.json"), "utf8"),
	) as { fixtures: Array<{ schema: string; expect: unknown }> };
	for (const [name, policy] of SEALED_ROOTS) {
		const future = manifest.fixtures.some(
			(entry) => entry.schema === name && (entry.expect as { kotlin?: string })?.kotlin === "unknown",
		);
		if (policy === "preserve" && !future) throw new Error(`${name} needs a future-kind protocol fixture`);
	}
}

type Json = Record<string, unknown>;

function zodToCleanJsonSchema(schema: z.ZodType): Json {
	// Strip format only; other schema metadata is preserved.
	const json = z.toJSONSchema(schema, { io: "input" }) as Json;
	delete json.$schema;
	const walk = (node: unknown): void => {
		if (typeof node !== "object" || node === null) return;
		if (Array.isArray(node)) {
			for (const item of node) walk(item);
			return;
		}
		const record = node as Json;
		if (typeof record.format === "string") delete record.format;
		for (const key in record) walk(record[key]);
	};
	walk(json);
	return json;
}

function discriminatorOf(schema: z.ZodType): string {
	const def = (schema as unknown as { _zod: { def: { discriminator?: string } } })._zod.def;
	if (!def.discriminator) throw new Error("schema has no discriminator");
	return def.discriminator;
}

function idOf(schema: z.ZodType): string {
	const id = z.globalRegistry.get(schema)?.id;
	if (!id) throw new Error("root schema missing .meta({ id })");
	return id;
}

const KOTLIN_KEYWORDS = new Set([
	"as",
	"break",
	"class",
	"continue",
	"do",
	"else",
	"false",
	"for",
	"fun",
	"if",
	"in",
	"interface",
	"is",
	"null",
	"object",
	"package",
	"return",
	"super",
	"this",
	"throw",
	"true",
	"try",
	"typealias",
	"typeof",
	"val",
	"var",
	"when",
	"while",
]);

function isKotlinIdentifier(value: string): boolean {
	return /^[A-Za-z_][A-Za-z0-9_]*$/.test(value) && !KOTLIN_KEYWORDS.has(value);
}

function kotlinIdentifier(value: string): string {
	return KOTLIN_KEYWORDS.has(value) ? `\`${value}\`` : value;
}

function kotlinConstName(name: string): string {
	return name.replace(/[a-z][A-Z]/g, (match) => `${match[0]}_${match[1]}`).toUpperCase();
}

type PhoneCapabilityCodegenSpec = {
	key: keyof typeof PHONE_CAPABILITIES;
	methodName: string;
	constantName: string;
	requestId: string;
	answerId: string;
};

function phoneCapabilityCodegenSpecs(): PhoneCapabilityCodegenSpec[] {
	const specs: PhoneCapabilityCodegenSpec[] = [];
	const methodOwners = new Map<string, string>();
	const constantOwners = new Map<string, string>();
	const schemaIdOwners = new Map<string, { key: string; side: string }>();

	for (const key of PHONE_CAPABILITY_KEYS) {
		const capability = PHONE_CAPABILITIES[key];
		const pieces = key.split(/[_-]/);
		if (!/^[A-Za-z][A-Za-z0-9]*(?:[_-][A-Za-z0-9]+)*$/.test(key)) {
			throw new Error(`${key}: capability key cannot form a Kotlin handler name`);
		}
		const methodName =
			pieces[0]!.charAt(0).toLowerCase() +
			pieces[0]!.slice(1) +
			pieces
				.slice(1)
				.map((piece) => piece.charAt(0).toUpperCase() + piece.slice(1))
				.join("");
		if (!isKotlinIdentifier(methodName)) {
			throw new Error(`${key}: handler name "${methodName}" is not a Kotlin identifier`);
		}
		const methodOwner = methodOwners.get(methodName);
		if (methodOwner) throw new Error(`${key}: handler name "${methodName}" collides with key "${methodOwner}"`);
		methodOwners.set(methodName, key);

		const constantName = kotlinConstName(key);
		if (!isKotlinIdentifier(constantName)) {
			throw new Error(`${key}: key constant "${constantName}" is not a Kotlin identifier`);
		}
		const constantOwner = constantOwners.get(constantName);
		if (constantOwner)
			throw new Error(`${key}: key constant "${constantName}" collides with key "${constantOwner}"`);
		constantOwners.set(constantName, key);

		const schemaIds: { side: string; schema: z.ZodType; id: string | undefined }[] = [
			{ side: "request", schema: capability.request, id: z.globalRegistry.get(capability.request)?.id },
			{ side: "answer", schema: capability.answer, id: z.globalRegistry.get(capability.answer)?.id },
		];
		for (const { side, schema, id } of schemaIds) {
			if (!id) throw new Error(`${key}: ${side} schema is missing .meta({ id })`);
			if (!isKotlinIdentifier(id)) {
				throw new Error(`${key}: ${side} schema id "${id}" is not a Kotlin identifier`);
			}
			const schemaOwner = schemaIdOwners.get(id);
			if (schemaOwner) {
				throw new Error(
					`${key}: ${side} schema id "${id}" collides with ${schemaOwner.key} ${schemaOwner.side}`,
				);
			}
			const rootOwner = ROOTS.find((root) => root !== schema && z.globalRegistry.get(root)?.id === id);
			if (rootOwner) {
				const capabilityOwner = PHONE_CAPABILITY_KEYS.find((ownerKey) => {
					const owner = PHONE_CAPABILITIES[ownerKey];
					return (
						(owner.request === rootOwner && ownerKey !== key) ||
						(owner.answer === rootOwner && ownerKey !== key)
					);
				});
				throw new Error(
					`${key}: ${side} schema id "${id}" collides with ${capabilityOwner ?? "another schema"}`,
				);
			}
			schemaIdOwners.set(id, { key, side });
		}

		specs.push({
			key,
			methodName,
			constantName,
			requestId: schemaIds[0]!.id!,
			answerId: schemaIds[1]!.id!,
		});
	}
	return specs;
}

const PHONE_CAPABILITY_SPECS = phoneCapabilityCodegenSpecs();

const INDENT = "\t";

function pascal(value: string): string {
	return value
		.split(/[_\-\s]+/)
		.map((part) => part.charAt(0).toUpperCase() + part.slice(1))
		.join("");
}

/** A nullable field arrives as a type array holding null, or as a two-member union with a null member. */
function nullableInner(node: Json): Json | null {
	const types = node.type;
	if (Array.isArray(types) && types.length === 2 && types.includes("null")) {
		return { ...node, type: types.find((type) => type !== "null") };
	}
	const members = (node.anyOf ?? node.oneOf) as Json[] | undefined;
	if (members?.length !== 2) return null;
	const nullIndex = members.findIndex((m) => (m as Json).type === "null");
	if (nullIndex === -1) return null;
	return members[1 - nullIndex] as Json;
}

/** Every type a field is typed as, so nothing can be referenced and never declared. */
const referenced = new Set<string>();

function kotlinType(node: Json, defs: Map<string, Json>): string {
	const ref = node.$ref as string | undefined;
	if (ref) {
		const name = ref.replace("#/$defs/", "");
		const target = defs.get(name);
		if (!target) throw new Error(`unresolved $ref ${ref}`);
		if (!target.properties && !target.oneOf && !target.anyOf) return kotlinType(target, defs);
		referenced.add(name);
		return name;
	}
	const inner = nullableInner(node);
	if (inner) return kotlinType(inner, defs);
	if (node.anyOf || node.oneOf) return "JsonElement";
	const type = node.type as string | undefined;
	switch (type) {
		case "string":
			return "String";
		case "integer":
			return "Long";
		case "number":
			return "Double";
		case "boolean":
			return "Boolean";
		case "array": {
			const items = node.items as Json | undefined;
			return `List<${items ? kotlinType(items, defs) : "JsonElement"}>`;
		}
		case "object":
			if (node.properties)
				throw new Error("inline object without $defs id - add .meta({ id }) to the sub-schema");
			return "JsonObject";
		default:
			return "JsonElement";
	}
}

function escapeKdoc(text: string): string {
	return text.replace(/\*\//g, "*&#47;").trim();
}

function kotlinString(value: string): string {
	return JSON.stringify(value).replace(/\$/g, "\\$");
}

function emitParams(node: Json, defs: Map<string, Json>, omit: Set<string>): string[] {
	const props = (node.properties ?? {}) as Record<string, Json>;
	const required = new Set((node.required as string[] | undefined) ?? []);
	const lines: string[] = [];
	for (const [name, prop] of Object.entries(props)) {
		if (omit.has(name)) continue;
		const baseType = kotlinType(prop, defs);
		const nullable = nullableInner(prop) !== null;
		const optional = !required.has(name) || nullable;
		const constValue = prop.const;
		const description = prop.description as string | undefined;
		if (description) lines.push(`${INDENT}/** ${escapeKdoc(description)} */`);
		if (prop.walked === true) lines.push(`${INDENT}@property:OpensWalk`);
		if (typeof constValue === "string") {
			if (required.has(name)) lines.push(`${INDENT}@EncodeDefault`);
			lines.push(`${INDENT}val ${kotlinIdentifier(name)}: ${baseType} = ${kotlinString(constValue)},`);
		} else if (constValue !== undefined) {
			if (typeof constValue !== "number") throw new Error(`unsupported const for ${name}`);
			const isInteger = Number.isInteger(constValue);
			const type = isInteger ? "Long" : baseType;
			const literal = isInteger ? `${constValue}L` : `${constValue}`;
			lines.push(
				required.has(name)
					? `${INDENT}val ${kotlinIdentifier(name)}: ${type},`
					: `${INDENT}val ${kotlinIdentifier(name)}: ${type} = ${literal},`,
			);
		} else if (optional) {
			// Absent and null are two shapes; no Json setting picks.
			const mode = required.has(name) ? "ALWAYS" : "NEVER";
			lines.push(`${INDENT}@EncodeDefault(EncodeDefault.Mode.${mode})`);
			lines.push(`${INDENT}val ${kotlinIdentifier(name)}: ${baseType}? = null,`);
		} else {
			lines.push(`${INDENT}val ${kotlinIdentifier(name)}: ${baseType},`);
		}
	}
	return lines;
}

/** Kotlin constructor for a value. */
function kotlinValue(typeName: string, value: unknown, node: Json = { $ref: `#/$defs/${typeName}` }): string {
	const ref = node.$ref as string | undefined;
	if (ref) {
		const name = ref.replace("#/$defs/", "");
		const target = defs.get(name);
		if (!target) throw new Error(`unresolved $ref ${ref}`);
		return kotlinValue(name, value, target);
	}
	const members = (node.oneOf ?? node.anyOf) as Json[] | undefined;
	if (members) {
		const schema = ROOTS.find((root) => idOf(root) === typeName);
		if (!schema) throw new Error(`${typeName} is not a sealed root`);
		const discriminator = discriminatorOf(schema);
		const record = value as Record<string, unknown>;
		const member = members.find((option) => {
			const props = (option.properties ?? {}) as Record<string, Json>;
			return props[discriminator]?.const === record[discriminator];
		});
		if (!member) throw new Error(`${typeName} has no member ${String(record[discriminator])}`);
		return `${typeName}.${pascal(record[discriminator] as string)}(${kotlinArgs(member, record, new Set([discriminator]))})`;
	}
	if (node.properties) return `${typeName}(${kotlinArgs(node, value as Record<string, unknown>, new Set())})`;
	if (typeof value === "string") return kotlinString(value);
	if (typeof value === "boolean") return String(value);
	throw new Error(`no Kotlin value for ${typeName}: ${JSON.stringify(value)}`);
}

function kotlinArgs(node: Json, record: Record<string, unknown>, omit: Set<string>): string {
	const props = (node.properties ?? {}) as Record<string, Json>;
	return Object.entries(props)
		.filter(([name]) => !omit.has(name) && record[name] !== undefined)
		.map(([name, prop]) => `${kotlinIdentifier(name)} = ${kotlinValue(name, record[name], prop)}`)
		.join(", ");
}

function emitDataClass(name: string, node: Json, defs: Map<string, Json>): string {
	const params = emitParams(node, defs, new Set());
	// Data classes require parameters.
	if (params.length === 0) return [`@Serializable`, `class ${name}`].join("\n");
	return [`@Serializable`, `data class ${name}(`, ...params, `)`].join("\n");
}

const PROTO_PACKAGE = "com.atelier_nyaarium.switchboard.proto";

function qualifyShadowed(line: string, memberName: string): string {
	return line.replace(new RegExp(`\\b${memberName}\\b`, "g"), `${PROTO_PACKAGE}.${memberName}`);
}

function emitSealedClass(name: string, node: Json, discriminator: string, defs: Map<string, Json>): string {
	// SerialName sets wire values.
	const members = (node.oneOf ?? node.anyOf) as Json[];
	if (!members) throw new Error(`sealed root ${name} has no oneOf`);
	const tolerant = SEALED_ROOTS.get(name) === "preserve";
	const out: string[] = tolerant
		? [`@Serializable(with = ${name}Serializer::class)`, `sealed class ${name} {`]
		: [
				`@Serializable`,
				`@OptIn(ExperimentalSerializationApi::class)`,
				`@JsonClassDiscriminator(${kotlinString(discriminator)})`,
				`sealed class ${name} {`,
			];
	const known: Array<{ kind: string; member: string }> = [];
	for (const member of members) {
		const props = (member.properties ?? {}) as Record<string, Json>;
		const kindValue = props[discriminator]?.const as string | undefined;
		if (!kindValue) throw new Error(`sealed member of ${name} lacks const ${discriminator}`);
		const memberName = pascal(kindValue);
		if (tolerant && memberName === "Unknown") throw new Error(`${name}: a member named Unknown hides the fallback`);
		known.push({ kind: kindValue, member: memberName });
		const params = emitParams(member, defs, new Set([discriminator])).map((line) =>
			qualifyShadowed(line, memberName),
		);
		out.push(`${INDENT}@Serializable`);
		out.push(`${INDENT}@SerialName(${kotlinString(kindValue)})`);
		if (params.length === 0) {
			out.push(`${INDENT}data object ${memberName} : ${name}()`);
		} else {
			out.push(`${INDENT}data class ${memberName}(`);
			out.push(...params.map((line) => `${INDENT}${line}`));
			out.push(`${INDENT}) : ${name}()`);
		}
		out.push("");
	}
	if (!tolerant) {
		while (out[out.length - 1] === "") out.pop();
		out.push(`}`);
		return out.join("\n");
	}
	out.push(`${INDENT}/** Unknown member, preserved as sent. */`);
	out.push(`${INDENT}data class Unknown(val ${discriminator}: String, val raw: JsonObject) : ${name}()`);
	out.push(`}`, "", emitTolerantSerializer(name, discriminator, known));
	return out.join("\n");
}

/** JSON-only unknown members round-trip. */
function emitTolerantSerializer(
	name: string,
	discriminator: string,
	known: Array<{ kind: string; member: string }>,
): string {
	const key = kotlinString(discriminator);
	const reads = known.map(
		({ kind, member }) =>
			`${INDENT.repeat(3)}${kotlinString(kind)} -> input.json.decodeFromJsonElement(${name}.${member}.serializer(), body)`,
	);
	const writes = known.map(
		({ kind, member }) =>
			`${INDENT.repeat(3)}is ${name}.${member} -> tagged(${kotlinString(kind)}, output.json.encodeToJsonElement(${name}.${member}.serializer(), value))`,
	);
	return [
		`object ${name}Serializer : KSerializer<${name}> {`,
		`${INDENT}override val descriptor: SerialDescriptor = buildClassSerialDescriptor(${kotlinString(name)})`,
		"",
		`${INDENT}override fun deserialize(decoder: Decoder): ${name} {`,
		`${INDENT}${INDENT}val input = decoder as? JsonDecoder ?: throw SerializationException(${kotlinString(`${name} reads JSON only`)})`,
		`${INDENT}${INDENT}val raw = input.decodeJsonElement().jsonObject`,
		`${INDENT}${INDENT}val body = JsonObject(raw - ${key})`,
		`${INDENT}${INDENT}val kind = (raw[${key}] as? JsonPrimitive)?.contentOrNull`,
		`${INDENT}${INDENT}return try {`,
		`${INDENT.repeat(3)}when (kind) {`,
		...reads.map((line) => `${INDENT}${line}`),
		`${INDENT.repeat(4)}else -> ${name}.Unknown(kind ?: "", raw)`,
		`${INDENT.repeat(3)}}`,
		`${INDENT}${INDENT}} catch (_: IllegalArgumentException) {`,
		`${INDENT.repeat(3)}// A known member this build cannot read whole.`,
		`${INDENT.repeat(3)}${name}.Unknown(kind ?: "", raw)`,
		`${INDENT}${INDENT}}`,
		`${INDENT}}`,
		"",
		`${INDENT}override fun serialize(encoder: Encoder, value: ${name}) {`,
		`${INDENT}${INDENT}val output = encoder as? JsonEncoder ?: throw SerializationException(${kotlinString(`${name} writes JSON only`)})`,
		`${INDENT}${INDENT}val element = when (value) {`,
		...writes,
		`${INDENT.repeat(3)}is ${name}.Unknown -> value.raw`,
		`${INDENT}${INDENT}}`,
		`${INDENT}${INDENT}output.encodeJsonElement(element)`,
		`${INDENT}}`,
		"",
		`${INDENT}private fun tagged(kind: String, body: JsonElement): JsonObject =`,
		`${INDENT}${INDENT}JsonObject(mapOf(${key} to JsonPrimitive(kind)) + body.jsonObject)`,
		`}`,
	].join("\n");
}

const defs = new Map<string, Json>();
const rootIds: string[] = [];

for (const schema of ROOTS) {
	const id = idOf(schema);
	const json = zodToCleanJsonSchema(schema);
	const nested = (json.$defs ?? {}) as Record<string, Json>;
	delete json.$defs;
	// A registered root converts to a $ref into its own $defs; the body there is the root's shape.
	const body = json.$ref === `#/$defs/${id}` ? (nested[id] as Json) : json;
	const guardedSet = (name: string, body: Json) => {
		const existing = defs.get(name);
		if (existing && JSON.stringify(existing) !== JSON.stringify(body)) {
			throw new Error(`conversion-root versus inline-object conflict: "${name}" maps to two different shapes`);
		}
		defs.set(name, body);
	};
	guardedSet(id, body);
	for (const [name, body] of Object.entries(nested)) {
		if (name === id) continue;
		guardedSet(name, body);
	}
	rootIds.push(id);
}

for (const spec of PHONE_CAPABILITY_SPECS) {
	for (const [side, id] of [
		["request", spec.requestId],
		["answer", spec.answerId],
	] as const) {
		const node = defs.get(id);
		if (!node?.properties) {
			throw new Error(`${spec.key}: ${side} schema id "${id}" does not resolve to a Kotlin class`);
		}
	}
}

const order = [...new Set([...rootIds, ...defs.keys()])];

function literalValues(schema: z.ZodType, field: string): string[] {
	const definition = (schema as unknown as { _def: { options?: unknown[]; shape?: Record<string, ZodInternal> } })
		._def;
	const options = definition.options ?? [];
	return options.flatMap((option) => {
		const shape = (option as { _def?: { shape?: Record<string, ZodInternal> } })._def?.shape;
		const values = shape?.[field]?._def.values;
		return values?.filter((value): value is string => typeof value === "string") ?? [];
	});
}

function objectLiteralValue(schema: z.ZodType, field: string): string[] {
	const shape = (schema as unknown as { _def: { shape: Record<string, ZodInternal> } })._def.shape;
	return shape[field]._def.values?.filter((value): value is string => typeof value === "string") ?? [];
}

type ZodInternal = { _def: { values?: unknown[] } };

const wireConstants: ReadonlyArray<readonly [string, string | number]> = [
	...Object.entries(ROUTER_PATHS).map(([name, value]) => [`ROUTER_PATH_${name}`, value] as const),
	["CONSOLE_TOKEN_HEADER", CONSOLE_TOKEN_HEADER],
	["BEARER_PREFIX", BEARER_PREFIX],
	...OWNER_OP_KIND_LIST.map((kind) => [`OWNER_OP_${kind}`, kind] as const),
	...Object.entries(SIGNING_TAGS).map(([name, value]) => [`SIGNING_TAG_${name}`, value] as const),
	["OP_OUTCOME_ACCEPTED", OP_OUTCOME_ACCEPTED],
	["OP_OUTCOME_REFUSED", OP_OUTCOME_REFUSED],
	["OP_REASON_NOT_ADMITTED", OP_REASON_NOT_ADMITTED],
	["OP_REASON_CLOCK_SKEW", OP_REASON_CLOCK_SKEW],
	["OP_REASON_NOT_SERVED", OP_REASON_NOT_SERVED],
	["SCHEDULE_REFUSED_TOO_MANY_FILES", SCHEDULE_REFUSED_TOO_MANY_FILES],
	["BOARD_OUTCOME_APPLIED", BOARD_OUTCOME_APPLIED],
	["CONSOLE_REASON_CURSOR_STALE", CONSOLE_REASON_CURSOR_STALE],
	["GATEWAY_ERROR_STALE_INCARNATION", GATEWAY_ERROR_STALE_INCARNATION],
	["GATEWAY_ERROR_NOT_REGISTERED", GATEWAY_ERROR_NOT_REGISTERED],
	["GATEWAY_ERROR_NOT_ADMITTED", GATEWAY_ERROR_NOT_ADMITTED],
	["GATEWAY_ERROR_INBOX_UNAVAILABLE", GATEWAY_ERROR_INBOX_UNAVAILABLE],
	["GATEWAY_REASON_NO_WAITER", GATEWAY_REASON_NO_WAITER],
	["CONTENT_NONCE_BYTES", CONTENT_NONCE_BYTES],
	["WIRE_NONCE_BYTES", WIRE_NONCE_BYTES],
	["ROUTINE_FORGET_DAYS_DEFAULT", ROUTINE_FORGET_DAYS_DEFAULT],
	["ROUTINE_FORGET_DAYS_MIN", ROUTINE_FORGET_DAYS_MIN],
	["ROUTINE_FORGET_DAYS_MAX", ROUTINE_FORGET_DAYS_MAX],
	["MAX_POLICY_NAME_LEN", MAX_POLICY_NAME_LEN],
	["ASSISTANT_RULE_CONDITIONS_MAX", ASSISTANT_RULE_CONDITIONS_MAX],
	["ASSISTANT_RULE_VALUE_MAX", ASSISTANT_RULE_VALUE_MAX],
	["CONDITION_VALUES_MAX", CONDITION_VALUES_MAX],
	["ASSISTANT_ROLE", ASSISTANT_ROLE],
	["PHONE_HOLD_PLANE", PHONE_HOLD_PLANE],
	["PHONE_HOLD_WINDOW_MS", PHONE_HOLD_WINDOW_MS],
	["PHONE_CAPABILITY_WAIT_MS", PHONE_CAPABILITY_WAIT_MS],
	["CONSOLE_VARIABLES_MAX", CONSOLE_VARIABLES_MAX],
	["CONSOLE_VALUE_BYTES", CONSOLE_VALUE_BYTES],
	["CONSOLE_VARIABLES_BYTES", CONSOLE_VARIABLES_BYTES],
	["CONSOLE_INSTANT_FLOOR", CONSOLE_INSTANT_FLOOR],
	["CONSOLE_INSTANT_CEILING", CONSOLE_INSTANT_CEILING],
	["CONSOLE_STRING_NEST_MAX", CONSOLE_STRING_NEST_MAX],
	["AUTOMATION_ACTIONS_MAX", AUTOMATION_ACTIONS_MAX],
	["AUTOMATION_INTERVAL_MAX_MIN", AUTOMATION_INTERVAL_MAX_MIN],
	["AUTOMATION_COOL_DOWN_MAX_SEC", AUTOMATION_COOL_DOWN_MAX_SEC],
	["AUTOMATION_HOLD_MAX_SEC", AUTOMATION_HOLD_MAX_SEC],
	["TRIGGER_SOURCE_MAX", TRIGGER_SOURCE_MAX],
	["MCP_NAME_MAX", MCP_NAME_MAX],
	["MCP_URL_MAX", MCP_URL_MAX],
	["MCP_INTERVAL_MAX_MIN", MCP_INTERVAL_MAX_MIN],
	["MCP_ARGS_MAX_BYTES", MCP_ARGS_MAX_BYTES],
	["MCP_HEADER_PATTERN", MCP_HEADER_RE.source],
	["MCP_SCHEME_PATTERN", MCP_SCHEME_RE.source],
	["AUTOMATION_LABEL_MAX", AUTOMATION_LABEL_MAX],
	["RETRY_FOR_MIN_DEFAULT", RETRY_FOR_MIN_DEFAULT],
	["RETRY_FOR_MIN_MIN", RETRY_FOR_MIN_MIN],
	["RETRY_FOR_MIN_MAX", RETRY_FOR_MIN_MAX],
	["FUNCTIONS_MAX", FUNCTIONS_MAX],
	["FUNCTION_STEPS_MAX", FUNCTION_STEPS_MAX],
	["FUNCTION_STEPS_TOTAL_MAX", FUNCTION_STEPS_TOTAL_MAX],
	["FUNCTION_PARAMS_MAX", FUNCTION_PARAMS_MAX],
	["FUNCTION_PARAM_NAME_PATTERN", PARAM_NAME_RE.source],
	["FUNCTION_PARAM_NAME_MAX", PARAM_NAME_MAX],
	["STEP_ARGS_MAX", STEP_ARGS_MAX],
	["STEP_TEXT_MAX", STEP_TEXT_MAX],
	["SWITCH_CASES_MAX", SWITCH_CASES_MAX],
	["SWITCH_CASE_VALUES_MAX", SWITCH_CASE_VALUES_MAX],
	["SCRIPT_SOURCE_MAX", SCRIPT_SOURCE_MAX],
	["WAIT_MINUTES_MAX", WAIT_MINUTES_MAX],
	["RUN_VARIABLES_MAX", RUN_VARIABLES_MAX],
	["WALK_ENTRIES_MAX", WALK_ENTRIES_MAX],
	["RUN_FRAMES_MAX", RUN_FRAMES_MAX],
	["FUNCTION_NAME_MAX", FUNCTION_NAME_MAX],
	["ASSISTANT_HOME_SEALED_MAX_BYTES", ASSISTANT_HOME_SEALED_MAX_BYTES],
];
const KOTLIN_INT_MAX = 2_147_483_647;
const kotlinConstType = (value: string | number) =>
	typeof value === "string" ? "String" : value > KOTLIN_INT_MAX ? "Long" : "Int";
const kotlinConstValue = (value: string | number) =>
	typeof value === "string" ? kotlinString(value) : value > KOTLIN_INT_MAX ? `${value}L` : `${value}`;
const wireConstantBlock = wireConstants
	.map(
		([name, value]) =>
			`${INDENT}${INDENT}const val ${kotlinConstName(name)}: ${kotlinConstType(value)} = ${kotlinConstValue(value)}`,
	)
	.join("\n");
const wireSetBlock = (name: string, values: readonly string[]) =>
	`${INDENT}${INDENT}val ${name}: Set<String> = setOf(${values.map(kotlinString).join(", ")})`;
/** Exhaustive on the phone. */
const wireEnumBlock = (name: string, values: readonly string[]) =>
	[
		`${INDENT}${INDENT}enum class ${name}(val wire: String) {`,
		...values.map((value) => `${INDENT}${INDENT}${INDENT}${kotlinConstName(value)}(${kotlinString(value)}),`),
		`${INDENT}${INDENT}}`,
	].join("\n");
const levelTableBlock = (name: string, table: Readonly<Record<string, string>>, valueEnum: string) =>
	[
		`${INDENT}${INDENT}enum class ${name}(val wire: String, val level: ${valueEnum}) {`,
		...Object.entries(table).map(
			([key, value]) =>
				`${INDENT}${INDENT}${INDENT}${kotlinConstName(key)}(${kotlinString(key)}, ${valueEnum}.${kotlinConstName(value)}),`,
		),
		`${INDENT}${INDENT}}`,
	].join("\n");
const consoleOpKinds = literalValues(ConsoleOpSchema, "kind");
const socketFrameTypes = literalValues(ConsoleSocketOutboundSchema, "type");
const keyOpKinds = [KeyRequestOpSchema, KeyGrantOpSchema, KeyReceiptOpSchema, KeyReceiptsReadOpSchema].flatMap(
	(schema) => objectLiteralValue(schema, "kind"),
);
const schemaConstantBlock = (name: string, values: string[]) =>
	[
		`${INDENT}${INDENT}object ${name} {`,
		...values.map(
			(value) =>
				`${INDENT}${INDENT}${INDENT}const val ${kotlinConstName(value)}: String = ${kotlinString(value)}`,
		),
		`${INDENT}${INDENT}}`,
	].join("\n");

const GENERATED_HEADER = `// Generated by scripts/codegen-kotlin.ts.
// Do not edit.`;

function emitPhoneCapabilityRegistry(): string {
	const phoneCapabilities = PHONE_CAPABILITY_SPECS.filter(({ key }) => PHONE_CAPABILITIES[key].where === "phone");
	const handlers = phoneCapabilities
		.map(({ key, methodName, requestId, answerId }) => {
			return [
				`${INDENT}suspend fun ${methodName}(`,
				`${INDENT}${INDENT}context: PhoneCapabilityContext,`,
				`${INDENT}${INDENT}request: ${requestId},`,
				`${INDENT}): ${answerId}`,
			].join("\n");
		})
		.join("\n\n");
	const bindings = phoneCapabilities
		.map(({ key, methodName, constantName, requestId, answerId }) => {
			const capability = PHONE_CAPABILITIES[key];
			const needs =
				capability.needs.length === 0
					? "emptyList()"
					: `listOf(${capability.needs.map(kotlinString).join(", ")})`;
			return [
				`${INDENT}${INDENT}bind(`,
				`${INDENT}${INDENT}${INDENT}PhoneCapability(`,
				`${INDENT}${INDENT}${INDENT}${INDENT}key = Protocol.Wire.PhoneCapabilityKey.${constantName},`,
				`${INDENT}${INDENT}${INDENT}${INDENT}kind = ${kotlinString(capability.kind)},`,
				`${INDENT}${INDENT}${INDENT}${INDENT}where = ${kotlinString(capability.where)},`,
				`${INDENT}${INDENT}${INDENT}${INDENT}needs = ${needs},`,
				`${INDENT}${INDENT}${INDENT}${INDENT}label = ${kotlinString(capability.label)},`,
				`${INDENT}${INDENT}${INDENT}${INDENT}requestSerializer = ${requestId}.serializer(),`,
				`${INDENT}${INDENT}${INDENT}${INDENT}answerSerializer = ${answerId}.serializer(),`,
				`${INDENT}${INDENT}${INDENT}${INDENT}handler = handlers::${methodName},`,
				`${INDENT}${INDENT}${INDENT}),`,
				`${INDENT}${INDENT})`,
			].join("\n");
		})
		.join(",\n");
	return `${GENERATED_HEADER}

package com.atelier_nyaarium.switchboard.proto

import com.atelier_nyaarium.switchboard.PhoneCapability
import com.atelier_nyaarium.switchboard.PhoneCapabilityBinding
import com.atelier_nyaarium.switchboard.PhoneCapabilityContext
import com.atelier_nyaarium.switchboard.bind

internal interface PhoneCapabilityHandlers {
${handlers}
}

internal fun phoneCapabilityBindings(handlers: PhoneCapabilityHandlers): Map<String, PhoneCapabilityBinding> =
	listOf<PhoneCapabilityBinding>(
${bindings}
	).associateBy { it.key }
`;
}

/** An enum in the catalogue's own order. */
function emitWireEnum(name: string, values: readonly string[]): string {
	const entries = values.map((value) => `${INDENT}${kotlinConstName(value)}(${kotlinString(value)}),`).join("\n");
	return `internal enum class ${name}(val wire: String) {\n${entries}\n}`;
}

function emitIntegrationRegistry(): string {
	const enumOf = (name: string, value: string) => `${name}.${kotlinConstName(value)}`;
	const needsOf = (needs: readonly IntegrationNeed[]) =>
		needs
			.map(
				(need) =>
					`IntegrationNeed(${kotlinString(need.key)}, ${enumOf("IntegrationNeedKind", need.kind)}, ${kotlinString(need.label)})`,
			)
			.join(", ");
	const entries = INTEGRATION_KEYS.map((key) => {
		const entry: IntegrationDeclaration = INTEGRATIONS[key];
		const needs = needsOf(entry.needs);
		const setup = entry.setup
			? `IntegrationSetup(${enumOf("IntegrationSetupKind", entry.setup.kind)}, ${enumOf("IntegrationSetupProtocol", entry.setup.protocol)}, ${kotlinString(entry.setup.networkPrefix)}, listOf(${needsOf(entry.setup.needs)}))`
			: "null";
		const acts = entry.acts
			.map(
				(act) =>
					`IntegrationAct(${kotlinString(act.key)}, ${kotlinString(act.label)}, ${enumOf("ActTier", act.tier)}, ${act.confirm === undefined ? "null" : kotlinString(act.confirm)}, ${kotlinValue("DeviceSettingPut", act.put)})`,
			)
			.join(", ");
		const capabilities = entry.capabilities.map((capability) => enumOf("DeviceCapability", capability)).join(", ");
		const strings = (values: readonly string[]) => `listOf(${values.map(kotlinString).join(", ")})`;
		const bluetooth = entry.bluetooth
			? `BluetoothMatch(${strings(entry.bluetooth.services)}, listOf(${entry.bluetooth.makerData
					.map(
						(marker) =>
							`MakerDataMarker(${marker.company}, ${kotlinString(marker.prefix)}, ${marker.withService === undefined ? "null" : kotlinString(marker.withService)})`,
					)
					.join(", ")}), ${strings(entry.bluetooth.excludeNames)}, listOf(${entry.bluetooth.excludeData
					.map((rule) => `MakerDataExclusion(${rule.company}, ${kotlinString(rule.pattern)})`)
					.join(", ")}), ${strings(entry.bluetooth.unsupportedNames)})`
			: "null";
		return [
			`${INDENT}${INDENT}Integration(`,
			`${INDENT}${INDENT}${INDENT}id = ${kotlinString(key)},`,
			`${INDENT}${INDENT}${INDENT}group = ${enumOf("IntegrationGroup", entry.group)},`,
			`${INDENT}${INDENT}${INDENT}label = ${kotlinString(entry.label)},`,
			`${INDENT}${INDENT}${INDENT}discovery = ${enumOf("IntegrationDiscovery", entry.discovery)},`,
			`${INDENT}${INDENT}${INDENT}needs = listOf(${needs}),`,
			`${INDENT}${INDENT}${INDENT}yields = ${enumOf("IntegrationYield", entry.yields)},`,
			`${INDENT}${INDENT}${INDENT}capabilities = listOf(${capabilities}),`,
			`${INDENT}${INDENT}${INDENT}acts = listOf(${acts}),`,
			`${INDENT}${INDENT}${INDENT}setup = ${setup},`,
			`${INDENT}${INDENT}${INDENT}bluetooth = ${bluetooth},`,
			`${INDENT}${INDENT}),`,
		].join("\n");
	}).join("\n");
	return `${GENERATED_HEADER}

package com.atelier_nyaarium.switchboard.proto

${emitWireEnum("IntegrationGroup", INTEGRATION_GROUPS)}

${emitWireEnum("IntegrationDiscovery", INTEGRATION_DISCOVERIES)}

${emitWireEnum("IntegrationYield", INTEGRATION_YIELDS)}

${emitWireEnum("IntegrationNeedKind", INTEGRATION_NEED_KINDS)}

${emitWireEnum("DeviceCapability", DEVICE_CAPABILITIES)}

${emitWireEnum("ActTier", ACT_TIERS)}

${emitWireEnum("IntegrationSetupKind", INTEGRATION_SETUP_KINDS)}

${emitWireEnum("IntegrationSetupProtocol", INTEGRATION_SETUP_PROTOCOLS)}

internal data class IntegrationNeed(val key: String, val kind: IntegrationNeedKind, val label: String)

internal data class IntegrationAct(val key: String, val label: String, val tier: ActTier, val confirm: String?, val put: DeviceSettingPut)

internal data class IntegrationSetup(
${INDENT}val kind: IntegrationSetupKind,
${INDENT}val protocol: IntegrationSetupProtocol,
${INDENT}val networkPrefix: String,
${INDENT}val needs: List<IntegrationNeed>,
)

internal data class MakerDataMarker(val company: Int, val prefix: String, val withService: String?)

internal data class MakerDataExclusion(val company: Int, val pattern: String)

internal data class BluetoothMatch(
${INDENT}val services: List<String>,
${INDENT}val makerData: List<MakerDataMarker>,
${INDENT}val excludeNames: List<String>,
${INDENT}val excludeData: List<MakerDataExclusion>,
${INDENT}val unsupportedNames: List<String>,
)

internal data class Integration(
${INDENT}val id: String,
${INDENT}val group: IntegrationGroup,
${INDENT}val label: String,
${INDENT}val discovery: IntegrationDiscovery,
${INDENT}val needs: List<IntegrationNeed>,
${INDENT}val yields: IntegrationYield,
${INDENT}val capabilities: List<DeviceCapability>,
${INDENT}val acts: List<IntegrationAct>,
${INDENT}val setup: IntegrationSetup?,
${INDENT}val bluetooth: BluetoothMatch?,
)

internal val INTEGRATIONS: List<Integration> =
${INDENT}listOf(
${entries}
${INDENT})
`;
}

function emitDeviceDefinitions(): string {
	const entries = SHIPPED_DEFINITIONS.map((definition) => {
		const sources = definition.match.sources
			.map(
				(source) =>
					`DeviceDefinitionMatchSource(${source.company}, ${kotlinString(source.prefix)}, ${source.minLength})`,
			)
			.join(", ");
		return [
			`${INDENT}${INDENT}DeviceDefinitionMatch(`,
			`${INDENT}${INDENT}${INDENT}key = ${kotlinString(definition.key)},`,
			`${INDENT}${INDENT}${INDENT}family = ${kotlinString(definition.family)},`,
			`${INDENT}${INDENT}${INDENT}models = listOf(${definition.models.map(kotlinString).join(", ")}),`,
			`${INDENT}${INDENT}${INDENT}namePrefix = ${definition.match.namePrefix === undefined ? "null" : kotlinString(definition.match.namePrefix)},`,
			`${INDENT}${INDENT}${INDENT}sources = listOf(${sources}),`,
			`${INDENT}${INDENT}),`,
		].join("\n");
	}).join("\n");
	return `${GENERATED_HEADER}

package com.atelier_nyaarium.switchboard.proto

internal data class DeviceDefinitionMatchSource(val company: Int, val prefix: String, val minLength: Int)

internal data class DeviceDefinitionMatch(
${INDENT}val key: String,
${INDENT}val family: String,
${INDENT}val models: List<String>,
${INDENT}val namePrefix: String?,
${INDENT}val sources: List<DeviceDefinitionMatchSource>,
)

internal val SHIPPED_DEVICE_DEFINITION_MATCHES: List<DeviceDefinitionMatch> =
${INDENT}listOf(
${entries}
${INDENT})
`;
}

function emitHarnessRegistry(): string {
	const spawnsId = idOf(HarnessSpawnsSchema);
	const spawnsProps = (defs.get(spawnsId)?.properties ?? {}) as Record<string, Json>;
	const named = SESSION_HARNESSES.map((harness) => {
		const entry = kotlinConstName(harness);
		if (!isKotlinIdentifier(harness) || !isKotlinIdentifier(entry)) {
			throw new Error(`${harness}: harness word is not a Kotlin identifier`);
		}
		if (!spawnsProps[harness]) throw new Error(`${harness}: ${spawnsId} has no list for it`);
		return { harness, entry, row: HARNESS[harness] };
	});
	const entries = named
		.map(({ harness, entry, row }) =>
			[
				`${INDENT}${entry}(`,
				`${INDENT}${INDENT}wire = ${kotlinString(harness)},`,
				`${INDENT}${INDENT}label = ${kotlinString(row.label)},`,
				`${INDENT}${INDENT}containers = ${row.containers},`,
				`${INDENT}${INDENT}slashPalette = listOf(`,
				...row.slashPalette.map(
					(macro) =>
						`${INDENT}${INDENT}${INDENT}SlashMacro(${kotlinString(macro.cmd)}, autoSend = ${macro.autoSend}),`,
				),
				`${INDENT}${INDENT}),`,
				`${INDENT}${INDENT}shellMacros = listOf(`,
				...row.shellMacros.map(
					(macro) =>
						`${INDENT}${INDENT}${INDENT}ShellMacro(${kotlinString(macro.label)}, ${kotlinString(macro.cmd)}),`,
				),
				`${INDENT}${INDENT}),`,
				`${INDENT}${INDENT}refusedKeys = listOf(${row.refusedKeys.map(kotlinString).join(", ")}),`,
				`${INDENT}${INDENT}goals = ${row.goals},`,
				`${INDENT}${INDENT}cuts = ${row.cuts},`,
				`${INDENT}),`,
			].join("\n"),
		)
		.join("\n");
	const lists = named
		.map(({ harness, entry }) => `${INDENT}${INDENT}SessionHarness.${entry} -> ${harness}`)
		.join("\n");
	return `${GENERATED_HEADER}

package com.atelier_nyaarium.switchboard.proto

/** \`autoSend\` false stages it for more typing. */
data class SlashMacro(val cmd: String, val autoSend: Boolean)

/** Typed into a bare shell. */
data class ShellMacro(val label: String, val cmd: String)

/** A session CLI, in offer order. */
enum class SessionHarness(
${INDENT}val wire: String,
${INDENT}val label: String,
${INDENT}val containers: Boolean,
${INDENT}val slashPalette: List<SlashMacro>,
${INDENT}val shellMacros: List<ShellMacro>,
${INDENT}/** Keys that end the app, never sent. */
${INDENT}val refusedKeys: List<String>,
${INDENT}/** Takes a typed \`/goal\` line. */
${INDENT}val goals: Boolean,
${INDENT}/** Supports targeted cuts. */
${INDENT}val cuts: Boolean,
) {
${entries}
}

/** One reading of a CLI word. Each reader states every case. */
sealed interface HarnessWord {
${INDENT}data class Named(val harness: SessionHarness) : HarnessWord

${INDENT}// skew:harness-unnamed: delete \`Unnamed\`, once every sender names its CLI.
${INDENT}data class Unnamed(val assumed: SessionHarness) : HarnessWord

${INDENT}/** A create that named none; its place resolves it. */
${INDENT}data object Unpicked : HarnessWord

${INDENT}/** A newer sender's CLI, as sent. */
${INDENT}data class Unknown(val word: String) : HarnessWord
}

/** What a sender naming no CLI ran. */
val UNNAMED_HARNESS: SessionHarness = SessionHarness.${kotlinConstName(UNNAMED_HARNESS)}

/** On the wire, a create that named no CLI. */
const val UNPICKED_WORD: String = ${kotlinString(UNPICKED_WORD)}

/** A stored pick: a CLI, or none, which takes the spawn point's only one. */
sealed interface CliPick {
${INDENT}val wire: String

${INDENT}data class Picked(val harness: SessionHarness) : CliPick {
${INDENT}${INDENT}override val wire: String get() = harness.wire
${INDENT}}

${INDENT}data object Unpicked : CliPick {
${INDENT}${INDENT}override val wire: String = UNPICKED_WORD
${INDENT}}
}

/** The one reading of a CLI word off the wire. */
fun readHarness(wire: String?): HarnessWord {
${INDENT}if (wire == null) return HarnessWord.Unnamed(UNNAMED_HARNESS)
${INDENT}if (wire == UNPICKED_WORD) return HarnessWord.Unpicked
${INDENT}val harness = SessionHarness.entries.find { it.wire == wire } ?: return HarnessWord.Unknown(wire)
${INDENT}return HarnessWord.Named(harness)
}

/** One CLI's spawn points. */
fun ${spawnsId}.spawnsOf(harness: SessionHarness): List<String>? =
${INDENT}when (harness) {
${lists}
${INDENT}}
`;
}

const blocks: string[] = [];
const declared = new Set<string>();
for (const name of order) {
	const node = defs.get(name);
	if (!node) continue;
	if (!node.properties && !node.oneOf && !node.anyOf) continue;
	if (SEALED_ROOTS.has(name)) {
		const schema = ROOTS.find((s) => idOf(s) === name);
		if (!schema) throw new Error(`sealed root ${name} not in ROOTS`);
		blocks.push(emitSealedClass(name, node, discriminatorOf(schema), defs));
		declared.add(name);
	} else if (node.properties) {
		blocks.push(emitDataClass(name, node, defs));
		declared.add(name);
	}
}

// A union no list names emits nothing at all, so a field typed as it used to fail only at Kotlin
// compile, and only for whoever ran that gate.
for (const name of referenced) {
	if (declared.has(name)) continue;
	throw new Error(`${name} is a field's type and nothing declares it; add it to ROOTS and SEALED_ROOTS`);
}

const header = `// generated from src/shared/schemas.ts + src/shared/console-protocol.ts - DO NOT EDIT.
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
${INDENT}const val CONSOLE_PROTOCOL_VERSION: Int = ${CONSOLE_PROTOCOL_VERSION}
${INDENT}const val CONSOLE_ANSWER_WAIT_MS: Long = ${CONSOLE_ANSWER_WAIT_MS}L
${INDENT}const val CREATE_SESSION_BOUND_MS: Long = ${CREATE_SESSION_BOUND_MS}L
${INDENT}const val FEDERATION_PROTOCOL_FLOOR: Int = ${FEDERATION_PROTOCOL_FLOOR}
${INDENT}const val FEDERATION_PROTOCOL_VERSION: Int = ${FEDERATION_PROTOCOL_VERSION}
${INDENT}const val MAX_HISTORY_COMMITS: Int = ${MAX_HISTORY_COMMITS}
${INDENT}const val DEVICE_MAX_RULES: Int = ${DEVICE_MAX_RULES}

${INDENT}object Wire {
${wireConstantBlock}

${wireSetBlock("CONSOLE_INSTANT_KEYS", CONSOLE_INSTANT_KEYS)}

${wireSetBlock("SCRIPT_RESERVED", SCRIPT_RESERVED)}

${wireEnumBlock("ConsoleCompletes", CONSOLE_COMPLETES)}

${wireEnumBlock("ActionParamKind", ACTION_PARAM_KINDS)}

${wireEnumBlock("CrossingDirection", CROSSING_DIRECTIONS)}

${wireEnumBlock("GivenType", GIVEN_TYPES)}

${wireEnumBlock("FunctionParamType", FUNCTION_PARAM_TYPES)}

${wireEnumBlock("StepKind", FUNCTION_STATEMENT_KINDS)}

${wireEnumBlock("AutomationSaveRefusalCode", AUTOMATION_SAVE_REFUSALS)}

${wireEnumBlock("AutomationSaveRecord", SAVE_RECORDS)}

${wireEnumBlock("AutomationIssueLevel", AUTOMATION_ISSUE_LEVELS)}

${levelTableBlock("IssueCause", ISSUE_LEVELS, "AutomationIssueLevel")}

${wireEnumBlock("AutomationRunRefusal", AUTOMATION_RUN_REFUSALS)}

${wireEnumBlock("McpFailureCode", MCP_FAILURE_CODES)}

${wireEnumBlock("McpRefusal", MCP_REFUSALS)}

${wireEnumBlock("RunOutcome", RUN_OUTCOMES)}

${wireEnumBlock("PolicyRefusalCode", POLICY_REFUSAL_CODES)}

${wireEnumBlock("VaultTypedWhyCode", VAULT_TYPED_WHY_CODES)}

${wireEnumBlock("VaultUnusableCode", VAULT_UNUSABLE_CODES)}

${wireEnumBlock("VaultAnswerRefusalCode", VAULT_ANSWER_REFUSAL_CODES)}

${schemaConstantBlock("ConsoleOpKind", consoleOpKinds)}

${schemaConstantBlock("SocketFrame", socketFrameTypes)}

${schemaConstantBlock("KeyOpKind", keyOpKinds)}

${schemaConstantBlock("RecordOutcome", [...ACTION_OUTCOMES])}

${schemaConstantBlock("PhoneCapabilityKey", [...PHONE_CAPABILITY_KEYS])}

${schemaConstantBlock("PhoneUnavailableReason", [...UNAVAILABLE_REASONS])}

${schemaConstantBlock("ScheduledFailureReason", [...SCHEDULED_FAILURE_REASONS])}

${schemaConstantBlock("DeviceKind", [...DEVICE_KINDS])}

${schemaConstantBlock("DeviceDriver", [...DEVICE_DRIVERS])}

${schemaConstantBlock("DeviceRadio", [...DEVICE_RADIOS])}

${schemaConstantBlock("DeviceState", [...DEVICE_STATES])}

${schemaConstantBlock("DeviceScheduleAction", [...DEVICE_ACTIONS])}

${schemaConstantBlock("DeviceVerb", [...DEVICE_VERBS])}

${schemaConstantBlock("DeviceCloudState", [...DEVICE_CLOUD_STATES])}

${schemaConstantBlock("DeviceRefusalCode", [...DEVICE_REFUSAL_CODES])}

${schemaConstantBlock("DeviceEffect", [...DEVICE_EFFECTS])}

${schemaConstantBlock("KasaSettingKey", [...KASA_SETTING_KEYS])}
${INDENT}}

${INDENT}/** Address and store separator. */
${INDENT}const val ADDRESS_SEP: String = ${kotlinString(ADDRESS_SEP)}

${INDENT}/** Channel key tag. */
${INDENT}const val CONV_TAG: String = ${kotlinString(CONV_TAG)}

${INDENT}/** Broadcast key tag. */
${INDENT}const val NOTICE_TAG: String = ${kotlinString(NOTICE_TAG)}

${INDENT}/** Default session. */
${INDENT}const val DEFAULT_SESSION: String = ${kotlinString(DEFAULT_SESSION)}

${INDENT}/** Address slug pattern. */
${INDENT}const val SLUG_PATTERN: String = ${kotlinString(SLUG_RE.source)}

${INDENT}const val MAX_SLUG_LEN: Int = ${MAX_SLUG_LEN}

${INDENT}const val MAX_CONV_ID_LEN: Int = ${MAX_CONV_ID_LEN}

${INDENT}/** Blob chunk size. */
${INDENT}const val BLOB_CHUNK_BYTES: Int = ${BLOB_CHUNK_BYTES}

${INDENT}/** Blob size limit. Enforced where the bytes land: a stated size is the sender's claim. */
${INDENT}const val MAX_BLOB_BYTES: Long = ${MAX_BLOB_BYTES}

${INDENT}/** Unprompted fetch threshold, not an attachment cap. The wire still carries MAX_BLOB_BYTES. */
${INDENT}const val BOARD_AUTO_DOWNLOAD_MAX_BYTES: Long = ${BOARD_AUTO_DOWNLOAD_MAX_BYTES}

${INDENT}/** Board attachment limit. */
${INDENT}const val BOARD_ATTACHMENTS_MAX: Int = ${BOARD_ATTACHMENTS_MAX}

${INDENT}/** File cap per message. */
${INDENT}const val CHANNEL_FILES_MAX: Int = ${CHANNEL_FILES_MAX}
}`;

/** Mirrors FieldRules.kt metadata. */
function emitFieldTypeTable(): string {
	const list = (values: readonly string[]) => `listOf(${values.map(kotlinString).join(", ")})`;
	const double = (value: number) => (Number.isInteger(value) ? `${value}.0` : String(value));
	const rows = FIELD_KINDS.map((kind) => {
		const row: FieldTypeRow = FIELD_TYPES[kind];
		return `${INDENT}${INDENT}${kotlinString(kind)} to FieldTypeRow(${kotlinString(kind)}, ${kotlinString(row.label)}, ${list(row.operators)}),`;
	});
	const labelsOf = (table: Readonly<Record<(typeof RULE_OPERATORS)[number], string>>) =>
		RULE_OPERATORS.map((operator) => `${kotlinString(operator)} to ${kotlinString(table[operator])}`).join(", ");
	const suffixes = UNITS.map((row) => `${kotlinString(row.unit)} to ${kotlinString(row.suffix)}`);
	const displays = UNIT_DISPLAYS.map(
		(row) =>
			`UnitDisplay(${kotlinString(row.unit)}, ${kotlinString(row.display)}, ${double(row.scale)}, ${double(row.offset)})`,
	);
	return [
		`data class FieldTypeRow(val kind: String, val label: String, val operators: List<String>)`,
		"",
		`/** shown = stored * scale + offset. */`,
		`data class UnitDisplay(val unit: String, val display: String, val scale: Double, val offset: Double)`,
		"",
		`object FieldTypes {`,
		`${INDENT}val ROWS: Map<String, FieldTypeRow> = mapOf(`,
		...rows,
		`${INDENT})`,
		`${INDENT}val OPERATOR_LABELS: Map<String, String> = mapOf(${labelsOf(OPERATOR_LABELS)})`,
		`${INDENT}/** A condition holding several values. */`,
		`${INDENT}val LIST_OPERATOR_LABELS: Map<String, String> = mapOf(${labelsOf(LIST_OPERATOR_LABELS)})`,
		`${INDENT}val UNIT_SUFFIXES: Map<String, String> = mapOf(${suffixes.join(", ")})`,
		`${INDENT}val UNIT_DISPLAYS: List<UnitDisplay> = listOf(${displays.join(", ")})`,
		`${INDENT}const val CONVERTED_DECIMALS: Int = ${CONVERTED_DECIMALS}`,
		`${INDENT}const val BYTES_PER_ROW: Int = ${BYTES_PER_ROW}`,
		`}`,
	].join("\n");
}

/** Mirrors automation-fit.ts's gives table. */
function emitTriggerGives(): string {
	const rows = Object.entries(AUTOMATION_TRIGGER_GIVES).map(
		([kind, gives]) =>
			`${INDENT}${INDENT}${kotlinString(kind)} to listOf(${gives
				.map(({ name, type }) => `TriggerGive(${kotlinString(name)}, ${kotlinString(type)})`)
				.join(", ")}),`,
	);
	return [
		`/** \`of_field\`: the watched field's own type. */`,
		`data class TriggerGive(val name: String, val type: String)`,
		"",
		`object TriggerGives {`,
		`${INDENT}const val OF_FIELD: String = ${kotlinString(GIVES_OF_FIELD)}`,
		`${INDENT}/** Every event gives these beside its source's fields. */`,
		`${INDENT}val EVENT_FIELDS: List<String> = listOf(${EVENT_GIVEN_FIELDS.map(kotlinString).join(", ")})`,
		`${INDENT}val BY_TRIGGER: Map<String, List<TriggerGive>> = mapOf(`,
		...rows,
		`${INDENT})`,
		`}`,
	].join("\n");
}

const output = `${[header, ...blocks, emitFieldTypeTable(), emitTriggerGives()].join("\n\n")}\n`;
const phoneCapabilityRegistryOutput = emitPhoneCapabilityRegistry();
const integrationRegistryOutput = emitIntegrationRegistry();
const deviceDefinitionsOutput = emitDeviceDefinitions();
const harnessRegistryOutput = emitHarnessRegistry();

function refusedPatterns(...sources: string[]): string[] {
	const found: string[] = [];
	for (const source of sources) {
		for (const [, name, literal] of source.matchAll(/const val (\w+_PATTERN): String = ("(?:[^"\\]|\\.)*")/g)) {
			const pattern: string = JSON.parse(literal.replace(/\\\$/g, "$"));
			if (unescapedBrace(pattern)) found.push(name);
		}
	}
	return found;
}

const refused = refusedPatterns(
	output,
	phoneCapabilityRegistryOutput,
	integrationRegistryOutput,
	deviceDefinitionsOutput,
	harnessRegistryOutput,
);
if (refused.length > 0) {
	throw new Error(`Android's regex engine refuses a bare } in ${refused.join(", ")}; escape it as \\}.`);
}

mkdirSync(dirname(OUT_PATH), { recursive: true });
writeFileSync(OUT_PATH, output);
mkdirSync(dirname(PHONE_CAPABILITY_REGISTRY_OUT_PATH), { recursive: true });
writeFileSync(PHONE_CAPABILITY_REGISTRY_OUT_PATH, phoneCapabilityRegistryOutput);
mkdirSync(dirname(INTEGRATION_REGISTRY_OUT_PATH), { recursive: true });
writeFileSync(INTEGRATION_REGISTRY_OUT_PATH, integrationRegistryOutput);
mkdirSync(dirname(DEVICE_DEFINITIONS_OUT_PATH), { recursive: true });
writeFileSync(DEVICE_DEFINITIONS_OUT_PATH, deviceDefinitionsOutput);
mkdirSync(dirname(HARNESS_REGISTRY_OUT_PATH), { recursive: true });
writeFileSync(HARNESS_REGISTRY_OUT_PATH, harnessRegistryOutput);
console.log(`Wrote ${OUT_PATH} (${blocks.length} types + constants).`);
console.log(`Wrote ${PHONE_CAPABILITY_REGISTRY_OUT_PATH} (phone capability registry).`);
console.log(`Wrote ${INTEGRATION_REGISTRY_OUT_PATH} (integration registry).`);
console.log(`Wrote ${DEVICE_DEFINITIONS_OUT_PATH} (shipped definition matchers).`);
console.log(`Wrote ${HARNESS_REGISTRY_OUT_PATH} (harness registry).`);
