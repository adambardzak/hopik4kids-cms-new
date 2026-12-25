import { notFound } from "next/navigation";
import { getArticle } from "@/lib/admin-data";
import { ArticleEditor } from "../article-editor";

export default async function UpravitAktualituPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const article = await getArticle(id).catch(() => null);
  if (!article) notFound();
  return <ArticleEditor article={article} />;
}
