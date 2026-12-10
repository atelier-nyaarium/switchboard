import { type DeviceCameraCredential, DeviceCameraCredentialSchema } from "../../../shared/schemasDevices.js";

/** Where a camera's credential is sealed; null refuses. */
export interface CameraVault {
	/** The entry's id; null unless created and granted. */
	seal(mac: string, value: string): Promise<string | null>;
	open(entry: string): Promise<string | null>;
	/** Drops the service's grant; the entry stays. */
	release(entry: string): void;
}

export function sealedCameraCredential(credential: DeviceCameraCredential): string {
	return JSON.stringify(credential);
}

/** Null when the value is no sealed credential. */
export function cameraAdminOf(value: string): string | null {
	let parsed: unknown;
	try {
		parsed = JSON.parse(value);
	} catch {
		return null;
	}
	const read = DeviceCameraCredentialSchema.safeParse(parsed);
	return read.success ? read.data.admin : null;
}
