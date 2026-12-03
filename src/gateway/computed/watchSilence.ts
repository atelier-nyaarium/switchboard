// When a watch stops answering, and answers again.

import type { WatchHealth } from "../mcp/mcpService.js";
import { clip } from "./automationOutbox.js";
import { SILENCE_HOLD_MS, type SilenceNotice, type Silences } from "./sensorSilence.js";

const without = (held: Silences, id: string): Silences => {
	const { [id]: _gone, ...watches } = held.watches;
	return { ...held, watches };
};

/** Each failure is told once, after the sensors' hold. */
export function watchNotices(
	stored: Silences,
	health: readonly WatchHealth[],
	now: number,
): { held: Silences; notices: SilenceNotice[] } {
	const ids = new Set(health.map((watch) => watch.id));
	const watches = Object.fromEntries(Object.entries(stored.watches).filter(([id]) => ids.has(id)));
	const notices = health.flatMap(({ id, name, answeredAt, failingSince, failure }): SilenceNotice[] => {
		const told = watches[id];
		const fields = { watch: clip(name), since: new Date(told?.since ?? failingSince ?? now).toISOString() };
		if (told) {
			if (answeredAt === undefined || answeredAt <= told.since) return [];
			return [
				{
					member: `watches:answered:${id}:${told.since}`,
					when: "quietly",
					sentence: `${name} answers again`,
					fields,
					settle: (held) => without(held, id),
				},
			];
		}
		if (failingSince === undefined || now - failingSince <= SILENCE_HOLD_MS) return [];
		return [
			{
				member: `watches:failing:${id}:${failingSince}`,
				when: "now",
				sentence: `${name} stopped answering`,
				fields: { ...fields, ...(failure ? { failure: failure.code } : {}) },
				settle: (held) => ({ ...held, watches: { ...held.watches, [id]: { since: failingSince } } }),
			},
		];
	});
	return { held: { ...stored, watches }, notices };
}
