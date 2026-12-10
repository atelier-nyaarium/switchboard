import type { Ambient } from "../../shared/ambient.js";
import { type Advert, familyOf, unsupported } from "../../shared/ble-recognition.js";
import { CONSOLE_ANSWER_WAIT_MS, CONSOLE_HOP_MARGIN_MS } from "../../shared/console-protocol.js";
import { definitionOf, identifies, SHIPPED_DEFINITIONS } from "../../shared/device-definitions/index.js";
import { type FieldRef, refKey } from "../../shared/expressions.js";
import { toDisplay } from "../../shared/field-types.js";
import { formatFieldValue } from "../../shared/field-values.js";
import type { TemperatureUnit } from "../../shared/schemasAssistant.js";
import type { AutomationDeviceOffer, AutomationNumberOffer } from "../../shared/schemasAutomation.js";
import { type DeviceWatchEntry, DeviceWatchFrameSchema } from "../../shared/schemasDeviceBluetooth.js";
import {
	type DeviceConsoleOp,
	type DeviceConsoleOpKind,
	type DeviceConsoleResult,
	type DeviceRadio,
	type DeviceRecord,
	DRIVER_KINDS,
	type DriverOf,
	deviceNameRefusal,
	sameSchedule,
} from "../../shared/schemasDevices.js";
import {
	type DeviceToolOp,
	type DeviceToolOpKind,
	type DeviceToolResult,
	dangerActOf,
} from "../../shared/schemasDeviceTool.js";
import { deviceCapabilitiesOf } from "../../shared/schemasIntegrations.js";
import { ASSISTANT_WAITS } from "../assistant/waits.js";
import type { WatchedReading } from "../computed/automations.js";
import type { FieldInput } from "../computed/computedFields.js";
import type { DeviceConsole } from "../console/consoleTypes.js";
import type { DeviceVerb, SensorReads } from "../devices/driver.js";
import { createHomeNetwork, type WifiNetworkRelay } from "../devices/homeNetwork.js";
import { KASA_CONNECT_MS, type KasaTransport } from "../devices/kasa/transport.js";
import {
	type CameraPlug,
	createDeviceRoad,
	Decline,
	type Outcome,
	type Plug,
	type Shape,
	type Slot,
	unwrap,
} from "../devices/road.js";
import { createDeviceScan, type KasaScanRelay } from "../devices/scan.js";
import { createSensorReadings } from "../devices/sensorReadings.js";
import { assistantShape, consoleShape } from "../devices/shapes.js";
import type { DeviceStore } from "../devices/store.js";
import { type CameraVault, sealedCameraCredential } from "../devices/tapo/credential.js";
import { cameraStateOf } from "../devices/tapo/tapoDriver.js";
import type { TapoTransport } from "../devices/tapo/transport.js";

const isSensorDriver = (family: string): family is DriverOf<"sensor"> =>
	(DRIVER_KINDS as Record<string, string>)[family] === "sensor";

/** Per-plug bounds. */
export const DEVICE_IDENTIFY_WAIT_MS = 3_000;
/** Past the connect bound, so a dead plug reads unreachable. */
export const DEVICE_READ_WAIT_MS = KASA_CONNECT_MS + 2_000;
/** Phones listen at low power. */
const DEVICE_SENSOR_STALE_AFTER_MS = { gateway: 15 * 60_000, phones: 30 * 60_000 } as const;

type Surface = "console" | "assistant";

/** Each surface's lease, the queue counted. */
const BOUND_MS: Readonly<Record<Surface, number>> = {
	console: CONSOLE_ANSWER_WAIT_MS - CONSOLE_HOP_MARGIN_MS,
	assistant: ASSISTANT_WAITS.action,
};

/** One automation attempt, the queue counted. */
export const AUTOMATION_ATTEMPT_MS = 15_000;

export interface DeviceStageDeps {
	dataDir: string;
	ambient: Ambient;
	relayToHost: KasaScanRelay & WifiNetworkRelay;
	transport?: KasaTransport;
	deviceStore?: DeviceStore;
	onChanged?: (deviceId: string) => void;
	onIngested?: (keys: readonly string[]) => void;
	temperatureUnit?: () => TemperatureUnit;
	sensors?: SensorReads;
	sightings?: (mac: string) => Advert | null;
	cameraVault?: CameraVault;
	/** The camera transport seam; tests route a fake camera through it. */
	tapoTransport?: TapoTransport;
}

export type SensorAnswer = Extract<DeviceConsoleResult<"device_read">, { kind: "sensor" }>;

/** A danger act needs `approved`. */
export type DeviceAssistant = <Op extends DeviceToolOp>(
	op: Op,
	approval?: "approved",
) => Promise<DeviceToolResult<Op["kind"]>>;

export interface DeviceStage {
	console: DeviceConsole;
	assistant: DeviceAssistant;
	automationSet: (id: string, verb: DeviceVerb) => Promise<Outcome<void>>;
	record: (id: string) => DeviceRecord | null;
	records: () => readonly DeviceRecord[];
	/** Unread rows included. */
	holds: (id: string) => boolean;
	deviceWatch: () => DeviceWatchEntry[];
	sensorInput: (ref: FieldRef) => FieldInput | null;
	sensorInputKeys: () => string[];
	/** Null unless a sensor reads that number. */
	watchedReading: (device: string, measure: string) => WatchedReading | null;
	/** What an automation may watch and set here. */
	automationOffers: () => { numbers: AutomationNumberOffer[]; devices: AutomationDeviceOffer[] };
	sensorRead: (id: string) => SensorAnswer | null;
	ingestGatewayAdvert: (mac: string, advert: Advert, at: number) => string[];
	flushReadings: () => boolean;
	close: () => Promise<void>;
}

type Body<K extends DeviceConsoleOpKind> = (
	surface: Surface,
	shape: Shape<DeviceConsoleResult<K>>,
	op: Extract<DeviceConsoleOp, { kind: K }>,
) => Promise<DeviceConsoleResult<K>>;

type Bodies = { [K in DeviceConsoleOpKind]: Body<K> };

/** Handler bodies; the road does the rest. */
export function composeDevices(deps: DeviceStageDeps): DeviceStage {
	const road = createDeviceRoad(deps);
	const runScan = createDeviceScan(deps.relayToHost);
	const readHomeNetwork = createHomeNetwork(deps.relayToHost);
	const nearbySightings = new Map<string, Advert>();
	const sensorReadings = createSensorReadings({
		record: (mac) => road.reads.get(mac),
		latest: (mac) => road.readings.latest(mac),
		now: () => deps.ambient.now(),
		staleAfterMs: DEVICE_SENSOR_STALE_AFTER_MS,
		extremes: road.readings.extremes,
	});
	const sensors = deps.sensors ?? sensorReadings;
	const sensorInput = sensorReadings.input;
	const sightings = (mac: string): Advert | null => nearbySightings.get(mac) ?? deps.sightings?.(mac) ?? null;
	const ingest = (mac: string, advert: Advert, at: number, radio: DeviceRadio): string[] | null => {
		const keys = road.ingest(mac, advert, at, radio);
		if (keys === null) return null;
		deps.onIngested?.(keys);
		return keys;
	};
	const deviceWatch = (): DeviceWatchEntry[] =>
		DeviceWatchFrameSchema.parse({
			type: "device_watch",
			watch: road.reads
				.list()
				.records.filter((record) => record.kind === "sensor" && record.radio === "gateway")
				.map((record) => ({
					mac: record.id,
					activeScan: record.definition
						? (definitionOf(record.definition)?.match.activeScan ?? false)
						: false,
				})),
		}).watch;
	const sensorAnswer = (record: DeviceRecord) => {
		const model = record.definition ? definitionOf(record.definition)?.models[0] : undefined;
		return {
			kind: "sensor" as const,
			...(model ? { model } : {}),
			...sensors.read(record),
			payloads: road.readings.payloads(record.id).map(({ advert, at, radio }) => ({
				...advert,
				data: { ...advert.data },
				services: [...advert.services],
				at,
				radio,
			})),
		};
	};

	const sensorInputKeys = (): string[] =>
		road.reads.list().records.flatMap((record) => {
			if (record.kind !== "sensor" || !record.definition) return [];
			const definition = definitionOf(record.definition);
			return (
				definition?.readings.map((reading) =>
					refKey({ source: "device", device: record.id, key: reading.key }),
				) ?? []
			);
		});
	const watchedReading = (device: string, measure: string): WatchedReading | null => {
		const record = road.reads.get(device);
		if (record?.kind !== "sensor" || !record.definition) return null;
		const spec = definitionOf(record.definition)?.readings.find((reading) => reading.key === measure)?.spec;
		if (spec?.kind !== "number") return null;
		const display = () => deps.temperatureUnit?.() ?? "C";
		return {
			label: `${record.name} ${spec.label.toLowerCase()}`,
			device: record.name,
			measure: spec.label,
			shown: (value) => formatFieldValue(spec, value, display()),
			inUnit: (value) => (spec.unit ? toDisplay(value, spec.unit, display()).value : value),
			now: () => {
				const held = sensorInput({ source: "device", device, key: measure })?.value;
				return held?.known && typeof held.value === "number" ? held.value : null;
			},
		};
	};
	const automationOffers = () => {
		const { records } = road.reads.list();
		const numbers = records.flatMap((record) => {
			if (record.kind !== "sensor" || !record.definition) return [];
			return (definitionOf(record.definition)?.readings ?? []).flatMap(({ key, spec }) =>
				spec.kind !== "number"
					? []
					: [
							{
								device: record.id,
								measure: key,
								label: `${record.name} ${spec.label.toLowerCase()}`,
								...(spec.unit ? { unit: spec.unit } : {}),
								decimals: spec.decimals ?? 0,
							},
						],
			);
		});
		const devices = records.flatMap((record) =>
			record.kind === "switch" ? [{ device: record.id, name: record.name }] : [],
		);
		return { numbers, devices };
	};
	const ingestGatewayAdvert = (mac: string, advert: Advert, at: number): string[] => {
		const record = road.reads.get(mac);
		return record?.kind === "sensor" && record.radio === "gateway"
			? (ingest(mac, advert, at, "gateway") ?? [])
			: [];
	};

	const bySensor = <A>(
		surface: Surface,
		shape: Shape<A>,
		id: string,
		sensor: (slot: Slot & { record: DeviceRecord }) => Promise<A>,
		plug: (plug: Plug) => Promise<A>,
	): Promise<A> =>
		road.reads.get(id)?.kind === "sensor"
			? road.onSlot(BOUND_MS[surface], shape, id, async (slot) => {
					if (slot.record?.kind !== "sensor") throw new Decline({ kind: "refused", code: "not_found" });
					return sensor({ ...slot, record: slot.record });
				})
			: road.onDevice(BOUND_MS[surface], shape, id, plug);

	/** No identify for sensors. */
	const addSensor = (
		slot: Slot,
		op: Extract<DeviceConsoleOp, { kind: "device_add" }>,
		radio: NonNullable<DeviceRecord["radio"]>,
	): DeviceRecord => {
		if (radio === "gateway" && runScan.bluetooth() === false) {
			throw new Decline({ kind: "refused", code: "no_radio", text: "this Gateway's host has no Bluetooth" });
		}
		// Phones pair from adverts.
		const heard = (radio === "phones" ? op.advert : undefined) ?? sightings(op.mac);
		if (!heard) throw new Decline({ kind: "refused", code: "not_found", text: "not heard nearby; scan again" });
		const family = familyOf(heard);
		if (family === null || !isSensorDriver(family) || unsupported(heard)) {
			throw new Decline({
				kind: "refused",
				code: "not_supported",
				text: "no catalogued sensor family sends this",
			});
		}
		if (op.definition !== undefined) {
			const definition = definitionOf(op.definition);
			if (!definition || definition.family !== family || !identifies(definition, heard)) {
				throw new Decline({
					kind: "refused",
					code: "invalid",
					text: "that definition does not read this device",
				});
			}
		}
		// Bind a unique match.
		const fits = SHIPPED_DEFINITIONS.filter((entry) => entry.family === family && identifies(entry, heard));
		const definition = op.definition ?? (fits.length === 1 ? fits[0]?.key : undefined);
		return unwrap(
			slot.write.addSensor({
				mac: op.mac,
				name: op.name,
				driver: family,
				radio,
				...(definition === undefined ? {} : { definition }),
			}),
		);
	};

	const relay = (plug: Plug, verb: DeviceVerb) =>
		plug.drive(
			(ctx) => plug.driver.set(plug.record, verb, ctx),
			verb === "toggle" ? "toggles-relay" : "confirms-relay",
		);

	/** The camera read answer; the road resolved the credential. */
	const cameraAnswer = async (camera: CameraPlug): Promise<DeviceConsoleResult<"device_read">> => {
		const read = await camera.drive((ctx) => camera.driver.read(camera.record, camera.password, ctx));
		return {
			kind: "camera",
			state: { state: cameraStateOf(read), readAt: read.readAt },
			...(read.model === undefined ? {} : { model: read.model }),
			...(read.firmware === undefined ? {} : { firmware: read.firmware }),
			...(read.alias === undefined ? {} : { alias: read.alias }),
			...(read.motion === undefined ? {} : { motion: read.motion }),
			...(read.person === undefined ? {} : { person: read.person }),
			...(read.alarm === undefined ? {} : { alarm: read.alarm }),
			...(read.sdCard === undefined ? {} : { sdCard: read.sdCard }),
			...(read.lastAlarm === undefined ? {} : { lastAlarm: read.lastAlarm }),
		};
	};

	const bodies: Bodies = {
		device_list: (surface, shape) =>
			road.operation(BOUND_MS[surface], shape, async () => {
				const bluetooth = runScan.bluetooth();
				return { kind: "ok", ...road.reads.list(), ...(bluetooth === undefined ? {} : { bluetooth }) };
			}),
		device_read: (surface, shape, op) => {
			if (road.reads.get(op.id)?.kind === "camera") {
				return road.onCamera(BOUND_MS[surface], shape, op.id, cameraAnswer);
			}
			return bySensor(
				surface,
				shape,
				op.id,
				async (slot) => ({
					...sensorAnswer(slot.record),
					...(surface === "assistant" ? { temperatureUnit: deps.temperatureUnit?.() ?? "C" } : {}),
				}),
				async (plug) => {
					const read = await plug.drive((ctx) => plug.driver.read(plug.record, ctx), "confirms-relay");
					// Settings fail alone.
					const settings = await plug.attempt((ctx) => plug.driver.settings(plug.record, ctx).read());
					return {
						kind: "ok",
						state: read.state,
						schedule: read.schedule,
						...(settings.ok ? { settings: settings.value } : {}),
					};
				},
			);
		},
		device_reading_post: async (_surface, shape, op) => {
			const record = road.reads.get(op.id);
			if (!record) return shape.decline({ kind: "refused", code: "not_found" });
			if (record.kind !== "sensor" || record.radio !== "phones")
				return shape.decline({ kind: "refused", code: "not_supported" });
			if (ingest(op.id, op.advert, op.at, "phones") === null) return shape.decline({ kind: "notStarted" });
			return { kind: "ok" };
		},
		device_scan: (surface, shape) =>
			road.operation(BOUND_MS[surface], shape, async (op) => {
				const found = await op.race(runScan());
				if (found.kind === "refused") throw new Decline({ kind: "refused", code: found.code });
				nearbySightings.clear();
				for (const device of found.nearby ?? []) {
					nearbySightings.set(device.mac, {
						...(device.name ? { name: device.name } : {}),
						data: device.data,
						services: device.services ?? [],
					});
				}
				for (const candidate of found.candidates) {
					await op.device(
						candidate.mac,
						async (slot) => {
							if (!slot.record || slot.record.address === candidate.address) return;
							await slot.identify(candidate.address, slot.record.id);
							slot.write.refreshAddress(candidate.address);
						},
						{ bound: DEVICE_IDENTIFY_WAIT_MS },
					);
				}
				return {
					kind: "ok",
					candidates: found.candidates,
					...(found.nearby ? { nearby: found.nearby } : {}),
					...(found.bluetooth === undefined ? {} : { bluetooth: found.bluetooth }),
				};
			}),
		device_home_network: (surface, shape) =>
			road.operation(BOUND_MS[surface], shape, async (op) => {
				const found = await op.race(readHomeNetwork());
				if (found.kind === "refused") throw new Decline({ kind: "refused", code: found.code });
				return { kind: "ok", ssid: found.ssid };
			}),
		device_add: (surface, shape, op) =>
			road.onSlot(BOUND_MS[surface], shape, op.mac, async (slot) => {
				const refusal = deviceNameRefusal(op.name);
				if (refusal) throw new Decline({ kind: "refused", code: "invalid", text: refusal });
				if (op.radio !== undefined) return { kind: "ok", record: addSensor(slot, op, op.radio) };
				if (op.driver === "tapo") {
					if (op.address === undefined)
						throw new Decline({ kind: "refused", code: "invalid", text: "a camera needs its address" });
					if (op.credential === undefined)
						throw new Decline({
							kind: "refused",
							code: "invalid",
							text: "a camera needs its minted credential",
						});
					const current = slot.record;
					if (current && current.kind !== "camera") {
						throw new Decline({
							kind: "refused",
							code: "invalid",
							text: "a device of another kind is stored at that id",
							record: current,
						});
					}
					await slot.identify(op.address, op.mac, op.credential.admin);
					const vault = deps.cameraVault;
					const sealed = sealedCameraCredential(op.credential);
					// A repeat seals nothing new.
					const held = current?.credential === undefined ? null : await vault?.open(current.credential);
					const entry = held === sealed ? current?.credential : await vault?.seal(op.mac, sealed);
					if (vault === undefined || entry === null || entry === undefined) {
						throw new Decline({
							kind: "refused",
							code: "write_failed",
							text: "the camera's credentials could not be sealed in the vault",
						});
					}
					const fields = { address: op.address, name: op.name, credential: entry };
					const written = current
						? slot.write.replaceCamera(fields)
						: slot.write.addCamera({ mac: op.mac, ...fields });
					// One credential stays granted.
					const rotated = current?.credential !== entry;
					if (!written.ok && rotated) vault.release(entry);
					if (written.ok && rotated && current?.credential !== undefined) vault.release(current.credential);
					return { kind: "ok", record: unwrap(written) };
				}
				if (op.address === undefined)
					throw new Decline({ kind: "refused", code: "invalid", text: "a switch needs its address" });
				const current = slot.record;
				if (current && current.address === op.address && current.name === op.name) {
					return { kind: "ok", record: current };
				}
				await slot.identify(op.address, op.mac);
				return {
					kind: "ok",
					record: unwrap(slot.write.add({ mac: op.mac, address: op.address, name: op.name })),
				};
			}),
		device_rename: (surface, shape, op) =>
			bySensor(
				surface,
				shape,
				op.id,
				// Sensor rename is local.
				async (slot) => ({ kind: "ok", record: unwrap(slot.write.rename(op.name, op.revision)) }),
				async (plug) => {
					const refusal = deviceNameRefusal(op.name);
					if (refusal)
						throw new Decline({ kind: "refused", code: "invalid", text: refusal, record: plug.record });
					if (plug.record.name === op.name)
						return { kind: "ok", record: unwrap(plug.write.rename(op.name, op.revision)) };
					plug.expect(op.revision);
					const { previous } = await plug.drive((ctx) => plug.driver.rename(plug.record, op.name, ctx));
					const committed = plug.write.rename(op.name, op.revision);
					if (committed.ok) return { kind: "ok", record: committed.value };
					const restored = await plug.attempt((ctx) =>
						plug.driver.rename(plug.record, previous ?? plug.record.name, ctx),
					);
					throw new Decline(restored.ok ? committed.why : { ...committed.why, effect: "unknown" });
				},
			),
		device_remove: (surface, shape, op) =>
			road.onSlot(BOUND_MS[surface], shape, op.id, async (slot) => {
				const credential = slot.record?.kind === "camera" ? slot.record.credential : undefined;
				unwrap(slot.write.remove(op.revision));
				if (credential !== undefined) deps.cameraVault?.release(credential);
				return { kind: "ok" };
			}),
		device_set: (surface, shape, op) =>
			road.onDevice(BOUND_MS[surface], shape, op.id, async (plug) => ({
				kind: "ok",
				state: await relay(plug, op.verb),
			})),
		device_schedule_put: (surface, shape, op) =>
			road.onDevice(BOUND_MS[surface], shape, op.id, async (plug) => {
				plug.expect(op.revision);
				const held = await plug.drive((ctx) => plug.driver.schedule(plug.record, ctx).read());
				if (!sameSchedule(held, op.base)) {
					throw new Decline({
						kind: "refused",
						code: "stale",
						text: "the plug's schedule changed since it was read",
					});
				}
				const schedule = await plug.drive((ctx) => plug.driver.schedule(plug.record, ctx).put(op.schedule));
				return { kind: "ok", schedule };
			}),
		device_setting_put: (surface, shape, op) =>
			road.onDevice(BOUND_MS[surface], shape, op.id, async (plug) => {
				plug.expect(op.revision);
				const settings = await plug.drive((ctx) => plug.driver.settings(plug.record, ctx).put(op.setting));
				return { kind: "ok", settings };
			}),
	};

	// Correlated union cast.
	const body = <K extends DeviceConsoleOpKind>(kind: K) => bodies[kind] as unknown as Body<DeviceConsoleOpKind>;

	const deviceConsole: DeviceConsole = (op) =>
		body(op.kind)("console", consoleShape(op.kind), op) as Promise<DeviceConsoleResult<never>>;

	const listForAssistant = (): Promise<DeviceToolResult<"device_list">> =>
		road.operation(BOUND_MS.assistant, assistantShape("device_list"), async (op) => {
			const devices = await Promise.all(
				road.reads.list().records.map(async (record) => {
					if (record.kind === "sensor") {
						const { id, name, kind, driver, radio, revision } = record;
						const { heardAt, stale } = sensors.read(record);
						return {
							id,
							name,
							kind,
							driver,
							...(radio === undefined ? {} : { radio }),
							revision,
							...(heardAt === undefined ? {} : { heardAt }),
							...(stale === undefined ? {} : { stale }),
						};
					}
					if (record.kind === "camera") {
						const outcome = await op.camera(
							record.id,
							async (camera) => {
								const read = await camera.drive((ctx) =>
									camera.driver.read(camera.record, camera.password, ctx),
								);
								return {
									record: camera.record,
									state: cameraStateOf(read),
								};
							},
							{ bound: DEVICE_READ_WAIT_MS },
						);
						if (!outcome.ok && outcome.why.kind === "refused") return null;
						const unreachable =
							!outcome.ok &&
							outcome.why.kind === "failed" &&
							(outcome.why.failure.kind === "unreachable" || outcome.why.failure.kind === "wrong_device");
						const { id, name, kind, driver, revision } = outcome.ok ? outcome.value.record : record;
						return {
							id,
							name,
							kind,
							driver,
							revision,
							state: outcome.ok
								? outcome.value.state
								: unreachable
									? ("unreachable" as const)
									: ("unknown" as const),
							capabilities: [...deviceCapabilitiesOf(driver)],
						};
					}
					const outcome = await op.plug(
						record.id,
						async (plug) => ({
							record: plug.record,
							state: (await plug.drive((ctx) => plug.driver.read(plug.record, ctx), "confirms-relay"))
								.state.state,
						}),
						{ bound: DEVICE_READ_WAIT_MS },
					);
					if (!outcome.ok && outcome.why.kind === "refused") return null;
					const unreachable =
						!outcome.ok &&
						outcome.why.kind === "failed" &&
						(outcome.why.failure.kind === "unreachable" || outcome.why.failure.kind === "wrong_device");
					const { id, name, kind, driver, revision } = outcome.ok ? outcome.value.record : record;
					return {
						id,
						name,
						kind,
						driver,
						revision,
						state: outcome.ok
							? outcome.value.state
							: unreachable
								? ("unreachable" as const)
								: ("unknown" as const),
						capabilities: [...deviceCapabilitiesOf(driver)],
					};
				}),
			);
			return { kind: "ok", devices: devices.filter((device) => device !== null) };
		});

	const assistantRun = <Op extends DeviceToolOp, A>(
		op: Op,
		approval: "approved" | undefined,
		shape: Shape<A>,
	): Promise<A> => {
		if (approval !== "approved" && "id" in op && dangerActOf(op, road.reads.get(op.id)?.driver)) {
			return Promise.resolve(
				shape.decline({ kind: "refused", code: "invalid", text: "this act needs the owner's approval" }),
			);
		}
		// Assistant schema narrows the body.
		const narrowed = shape as unknown as Shape<DeviceConsoleResult<Op["kind"]>>;
		return body(op.kind)("assistant", narrowed, op) as unknown as Promise<A>;
	};

	const assistant: DeviceAssistant = <Op extends DeviceToolOp>(op: Op, approval?: "approved") => {
		type Result = Promise<DeviceToolResult<Op["kind"]>>;
		if (op.kind === "device_list") return listForAssistant() as Result;
		return assistantRun(op, approval, assistantShape(op.kind as DeviceToolOpKind)) as Result;
	};

	const automationSet: DeviceStage["automationSet"] = (id, verb) =>
		road.operation(AUTOMATION_ATTEMPT_MS, { decline: (why): Outcome<void> => ({ ok: false, why }) }, (op) =>
			op.plug(id, async (plug) => {
				await relay(plug, verb);
			}),
		);

	return {
		console: deviceConsole,
		assistant,
		automationSet,
		record: (id) => road.reads.get(id),
		records: () => road.reads.list().records,
		holds: (id) => road.reads.holds(id),
		sensorRead: (id) => {
			const record = road.reads.get(id);
			return record?.kind === "sensor" ? sensorAnswer(record) : null;
		},
		deviceWatch,
		sensorInput,
		watchedReading,
		automationOffers,
		sensorInputKeys,
		ingestGatewayAdvert,
		flushReadings: road.flushReadings,
		close: road.close,
	};
}
