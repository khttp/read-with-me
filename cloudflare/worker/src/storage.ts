export interface StoredPdf {
  body: ReadableStream;
  size: number;
  writeHttpMetadata(headers: Headers): void;
}

export interface PdfStorageProvider {
  put(key: string, body: ReadableStream, expectedSize: number): Promise<number>;
  get(key: string): Promise<StoredPdf | null>;
  delete(keys: string | string[]): Promise<void>;
}

export class R2PdfStorageProvider implements PdfStorageProvider {
  constructor(private readonly bucket: R2Bucket) {}

  async put(key: string, body: ReadableStream, expectedSize: number): Promise<number> {
    await this.bucket.put(key, body, {
      httpMetadata: { contentType: "application/pdf" },
    });
    const storedObject = await this.bucket.head(key);
    if (!storedObject || storedObject.size !== expectedSize) {
      throw new Error("The uploaded file size did not match the selected PDF.");
    }
    return storedObject.size;
  }

  async get(key: string): Promise<StoredPdf | null> {
    const object = await this.bucket.get(key);
    if (!object) return null;
    return {
      body: object.body,
      size: object.size,
      writeHttpMetadata: (headers) => object.writeHttpMetadata(headers),
    };
  }

  async delete(keys: string | string[]): Promise<void> {
    const objectKeys = typeof keys === "string" ? [keys] : keys;
    for (let index = 0; index < objectKeys.length; index += 1000) {
      await this.bucket.delete(objectKeys.slice(index, index + 1000));
    }
  }
}
